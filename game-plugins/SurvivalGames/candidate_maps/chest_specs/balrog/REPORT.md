# Balrog chest survey (agent report, 2026-11-29)

Coordinates are view-world (`sgview_balrog`) coordinates. Files: chests.csv / chests.json (final plan), existing_chests_dropped.csv, topdown_chests.png, topdown_plain.png.

## Size
- Full extent: x -208..111, z -864..-433, y 0..255. A ~250-high netherrack cavern over a lava sea (y 1-2).
- Walkable from the central disc: x -165..62, z -824..-500 (~228 x 324), multi-level (main deck y 3-12, catwalks to y ~100).
- Proposed border: 256 x 256 centred (-64,-624) -> x -192..63, z -752..-497. Keeps 85 % of walkable floor and 179 of 193 chests.
- Outside: north strip z -824..-753 (lava lattice, half of a second disc, chain path, 13 chests), east margin (1 chest), south tip, west rock wall.

## Chests
- Existing: 193 single chests (no barrels/trapped/ender). Inside border 179 (27 centre pyramid + 152 elsewhere).
- Final plan: **191 = 12 centre + 25 good + 154 normal** (64 kept + 90 added normal). Every reachable floor cell within 26.4 of a chest (mean 8.8).
- Dropped 63 inside: 35 unreachable, 18 sealed, 6 on the spawn disc, 2 at border, 2 clumped.
- Good tier: 17 walkable tower/balcony/nook/edge spots (y 10-97), 8 need a sprint jump. None within 25 of a pad.
- Quadrants: SE 54, NW 49, SW 41, NE 35 (NE is solid netherrack, sparse).
- To strip: 107 dispensers, 95 hoppers, 26 droppers, redstone, 3,417 moving_piston, pistons, rails, fire, infested blocks.

## Centre
- Natural centre: round stone-brick disc at (-66, 9, -623), walkable radius ~21.5, an island in lava reached by bridges.
- Existing cornucopia: stepped 27-chest pyramid; top two steps = 12 chests kept as centre tier.
- Pads: 10 x 5x5 fit at radius 17-18 as is; radius 20 needs the deck widened ~2 blocks. Radius 40 impossible (lava).
- Clear: ~35 columns on the west rim, 3 stray chests on the disc. Nothing to flatten.

## Problems
1. Lava everywhere, narrow bridges: many falls / lava deaths.
2. Redstone machinery must be stripped.
3. Pads cannot sit outside the Last Stand box (MCC-style anyway).
4. Few narrow disc exits: all 10 teams funnel through the same bridges.
5. 35 unreachable chests (e.g. ladder tower at (-10,79..101,-646) starts mid-air); a bridge would make a good risky chest.
6. NE quadrant sparse; west side is solid wall.
7. Structures run to y 250: consider a height limit for the Last Stand.

## Open questions for the owner
- Keep lava and bridges, or add floor / bridge fill?
- Drop the north strip, or shift the border north (mound off-centre)?
- Pad radius 18 (fits) or 20 (widen the disc)?
- 13 jump-only chests OK, or bridge the gaps?
