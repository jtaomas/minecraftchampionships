# SG centre template (cornucopia + 10 pads at r=20)

Design only. Nothing was pasted into a map, committed, or run on the server. Regenerate everything with
`python -I centre_template.py && python -I render.py` (needs pillow).

Based on MCC Copper Forest (frames 020840 overhead, 015935 countdown) and Dappled Farm (025115): small pool-and-pyramid / stepped fountain,
coloured flat pads about 5 across on a tight ring, broken dirt ground with white/grey rock heaps, dark stump clusters, green patches and trenches.

Files: `template.json` (palette + 9186 blocks, relative x,y,z), `layout.json` (pads, 40 slots, 12 chests), `palettes.json` (token -> block per map),
`mcmi/centre_<palette>.mcmi.gz` (same MCMI container as BattleBox imported arenas), `metrics.json`, renders (`template_top.png`, `template_iso_a.png`,
`template_iso_b.png`, `palettes_preview.png`, `side_by_side_mcc.png`, `side_by_side_mcc_countdown.png`, plus two extra camera views).

## Coordinates
x east, z south, y up, angle 0 = +x turning toward +z. Origin (0,0,0) = top surface block of the mound rim (the bowl floor). Things stand on y=1.
Pad ring terrace is at y=3 (pad surfaces 2-4), so the centre sits in a **3-deep bowl** (MAP_SPEC 4.1 "bowl 3-6 below the ring").

## Dimensions
- **Footprint: circle radius 30** (template blocks, y -3 .. 33). Template covers the whole inscribed circle of the Last Stand box (half 26); the box corners (r up to 36.8) are host terrain.
- Mound: radius 7.2 (about 14-15 across). Rim r 6.2-7.2 (y0), pool r 4.5-6.2 (floor y-1, water y0, 1 deep), T1 r<=4.5 top y2, T2 r<=3.0 top y4. 4 axis strips (3 wide) are bridges/stairs: stair row at axis distance 5 (y1), T1 edge at 4, stair row at 3 (y3), T2. Mound height +4 above rim.
- Landmark "fountain obelisk": 3x3 shaft y5-20, plus-section y21-26, 1x1 mast y27-31, crown y32 (sea lantern), lightning rod y33. **Top = 33 above the rim**, 30 above the pad ring (>= 28 OK).
- Ground: bowl floor y0 to r=9, rising 1 per 2 blocks to the ring terrace y3 at r=14. 3 V-ravines (width ~7, floor 3 below local) in gaps at 90/198/306 deg from r=13, 4 stepped mesas (+3) at r=24 in gaps 54/162/234/342, 10 tall blockers at r=11.8 (one per gap), a cover cluster behind each pad at r=27.5, 3 big rock heaps at r=19.5, scattered bushes. Max slope between neighbouring ground cells is 1 (walkable everywhere); only the pool-to-T1 wall is 3.
- Relief inside the Last Stand box: 10.9 % of walkable cells are >=3 off the ring height, 20.5 % >=2 off; 152 cover cells. This is **below MAP_SPEC 4.1's 30 %** target (that was written for r=40). Getting 30 % needs a much deeper bowl or higher mesas; I judged it not worth it (open question 2).

## Pad ring
10 pads, centre radius 20 (19.92-20.0 after rounding), 36 deg apart, pad 0 on +x. Pad 5x5, slots 2x2 at offsets (+-1,+-1) i.e. on block centres, 2 apart. Neighbour centre distance 12.4, edge-to-edge 7.4 (MCC-like; spec's 14 minimum does not hold at r=20). Each pad has a 1-block apron and a 3-wide clear lane to the mound; all cover keeps >= 3 blocks from pad edges.
Base is light grey concrete (game recolours to team concrete). Corner distance 23.5 and the stage-2 border edge (half 52) leave 28 spare.

| pad | centre x,z | surface y | yaw |
|---|---|---|---|
| 0 | 20, 0 | 3 | 90.0 |
| 1 | 16, 12 | 4 | 126.9 |
| 2 | 6, 19 | 2 | 162.5 |
| 3 | -6, 19 | 3 | -162.5 |
| 4 | -16, 12 | 4 | -126.9 |
| 5 | -20, 0 | 3 | -90.0 |
| 6 | -16, -12 | 2 | -53.1 |
| 7 | -6, -19 | 4 | -17.5 |
| 8 | 6, -19 | 3 | 17.5 |
| 9 | 16, -12 | 2 | 53.1 |

Slots of a pad = (cx+-1+0.5, y+1, cz+-1+0.5), yaw as in the table (same formula as `TeamPads`). All 40 are in `layout.json`. Pad heights differ by at most 2 (spec: 4).
Line of sight (ray at eye height, 0.25 steps): each pad sees 3-5 of the other 9 (neighbours +-1, +-2 and sometimes one across the bowl); spec's "<= 3" is not reachable at r=20 without blocking the pad-to-mound lane. Every pad reaches all 12 chests on foot (BFS, step up <= 1).

## 12 centre chests (tier `centre`, all single, base block white concrete)
| level | y (chest) | x,z (all four sign combos) | facing |
|---|---|---|---|
| ground (rim) | 1 | (+-5, +-5) | east/west by sign of x |
| mid (T1, +2) | 3 | (+-3, +-3) | south/north by sign of z |
| top (T2, +4) | 5 | (+-2, +-2) | east/west by sign of x |

Full list in `layout.json`. Distance from centre 2.8 / 4.2 / 7.1, so all within the code's "<= 20 = cornucopia" rule, but see engineering below.

## Palette swaps (`palettes.json`)
Tokens: GROUND_TOP/ALT/ACCENT/SUB, ROCK_A/B, STUMP, BUSH, POOL_FLOOR/LIQ, RIM, MOUND_1/2, STAIR, SHAFT, TRIM, CROWN, CROWN_TOP. PAD_BASE and CHEST_BASE are fixed. 18 tokens total.
| token | default (MCC copper) | Balrog | Imaginaerum | Winter Wonderland |
|---|---|---|---|---|
| GROUND_TOP / ALT / ACCENT | coarse dirt / dirt / grass | blackstone / basalt / gravel | grass / coarse dirt / moss | snow block / podzol / gravel |
| ROCK_A / B | diorite / andesite | tuff / smooth basalt | calcite / smooth quartz | stone / andesite |
| STUMP / BUSH | dark oak log / oak leaves | dark oak log / azalea leaves | birch log / flowering azalea | spruce log / spruce leaves |
| RIM, MOUND_1, MOUND_2, STAIR | polished andesite, stone brick, smooth stone | polished blackstone brick, deepslate brick, polished deepslate | quartz brick, smooth quartz, quartz brick | stone brick, spruce planks, stripped spruce log |
| SHAFT / TRIM | stone brick / polished andesite | deepslate tiles / chiseled blackstone | quartz pillar / blue terracotta | stripped spruce / stone brick |
| CROWN | sea lantern | shroomlight (ember) | sea lantern | sea lantern |
All keep the pool as water (a lava or ice pool would be dangerous or slippery). Colours are proposals made without seeing each map's real ground; see `palettes_preview.png`. No pad-colour concrete or red/gold is used.

## Ground prep per map
1. Pick centre (x,z) and y0 (= rim level = host ground minus 3; the ring terrace y0+3 should match natural ground height). Need y0-3 .. y0+41 inside the map's build height.
2. Clear cylinder r=34, y0-3 .. y0+41 to air (trees, builds, water, chests, entities), including leaves overhanging into it.
3. Paste the template (blocks fill the top 3 layers of each column), then fill each column below with GROUND_SUB down to the first natural solid (max 12).
4. Blend r 30-42: re-grade host terrain to the template edge height with steps of <= 1.
5. **Keep-out for builds: r=36** around the centre (nothing of the host map may remain; also keep the vertical column r<=5 clear above y0+34, no overhead builds). Host chests must not stand within 12 of a pad centre (spec 3.3) - with the ring at 20 that removes the whole r 8-32 annulus of host loot, so the host map should have none there.
6. Flatten need: none beyond the clear/regrade, because the template carries its own relief; the host's ground should be roughly within +-3 of y0+3 around r=30-42 to blend without cliffs.

## Mapping to code (engineering needed, none done here)
- `TeamPads.build` scores and searches ring sites at `padMin=24`, and `construct` builds the pad; for a template map it should be bypassed. Add `TeamPads.useFixed(world, List<PadSpec>, concretes, groupSizes)` that only sets the 5x5 PAD_BASE blocks of used pads to the team concrete (journalled, so `restore` works), returns `Pad` records with slots from the template, and leaves unused pads grey. Call site: `SurvivalGamesGame` around line 647-651.
- Slot fix: current `construct` puts a 2x2 grid at `px+0.5+-1.0` = block edges; template slots are on block centres (cx+-1+0.5). Use the template slots in fixed mode (do not recompute).
- `map.yml` v2 already defines `pads: [{slot, center, half, y, yaw}]` and `build_pads: false` (MAP_SPEC 9.5); the loader (`ImportedSgLoader.parseOne`) currently ignores them. Generate the `pads` and `chests` entries (world coords = centre + offsets above) from `layout.json` at import time. Pad index to team is random each game.
- Chest tiering at `SurvivalGamesGame` line ~532 uses `dist <= 20 -> CORNUCOPIA`. With pads at r=20 and the template around, use the explicit 12 centre coordinates (tier from map.yml `chests`) instead of the radius rule.
- Border/Last Stand centre = mound centre (0,0); no other change.

## Open questions for the owner
1. Bowl (centre 3 below the pads) vs flat: the bowl gives relief and some cover but needs excavation 3 deep under the centre on each map (and no water table issues). Alternative: raise the centre 3 on a plateau (landmark then 36 high).
2. Accept relief 10.9 % (>=3 off) / 20.5 % (>=2) and pad LOS of 3-5 instead of the spec's 30 % and <= 3?
3. Pad edge-to-edge gap of 7.4 (spec said >= 14): fine for MCC faithfulness?
4. Landmark is a plain stone obelisk (thin silhouette). MCC's is a theme object (tower, ladder tower). Want a per-map landmark (Balrog tower, Imaginaerum ferris/carousel pole, Winter tree/clock) on the same 3x3 footprint and 33 top, instead of the shared obelisk?
5. Palette colours need a check against each map's real ground and sky once the centre is chosen; centre location per map is not chosen yet.
6. Mound chests are all on the diagonals, 12 total (1.2 per team) as in the spec; OK, or more at the rim?
