# Hive Winter Wonderland chest survey (agent report, 2026-11-29)

Coordinates are view-world (`sgview_winter_wonderland`) coordinates. Files: chests.csv / chests.json, topdown_chests.png, topdown_plain.png, topdown_overview.png.

## Size
- Loaded area x -296..293, z -290..310; mostly flat filler plus a ring of snowy mountains.
- Real map: a circular snow basin ~370-390 across (centre ~(-11,-15)). Builds x -190..180, z -190..175, ground y 13-20, east plateau y ~41, central tree to y ~67.
- Playable basin ~110,000 m2 = 1.7 x the 256 border: must be cropped.
- Proposed border: 256 x 256 centred (-9,-3) -> x -137..118, z -131..124 (95 % walkable).
- Inside: central plaza, river, snowflake plaza, east half of west town, Santa's workshop, south town, north train track and candy-cane field, most of the east village.
- Outside: west ice-dome complex and maze, far NW blue buildings, east edge of east village, far N/S strips, mountains. A 288 border (x -153..135) keeps more west and east.

## Chests
- Existing: **none** (no chest, barrel, ender chest or shulker anywhere). All are new.
- Plan: **190 = 12 centre + 22 good + 156 normal**. Centre rows are placeholders (r=7 ring at y 20).
- Quadrants 44/46/46/42; every 64x64 cell has 8-14. Farthest walkable point 18 from a chest (mean 7.7).
- Mix: 39 % open, 37 % interior, 14 % hidden, 10 % roof/upper floor. Good tier: 11 roofs/upper floors (up to 27 above ground), 8 hidden nooks, 3 interiors; all beyond Chebyshev 52, none within 30 of a pad.
- Each chest checked on a full floor block, air above, reachable from the plaza.
- Place notes are generated; someone should walk the map. No contrasting base blocks yet.

## Centre
- Existing circular plaza at (-9,-3): spruce-stair ring (r ~28), flat quartz ring at y 19 (r ~14-23), pool + big Christmas tree in the middle, 8 paved arms, roads and river all point at it.
- Pads at r=20 land on the flat quartz ring; 10 x 5x5 fit. The 52 Last Stand fits inside the plaza.
- Cornucopia: replace the pool/tree base with the mound; the tree can stay as the landmark.
- No existing spawn positions: the pad ring is new.

## Problems
1. Crop loses the west ice-dome complex (one of the best builds).
2. r=20 pads are 12.5 apart with open sight across the plaza.
3. Some pads have < 2 normal chests 10-20 away (the plaza is empty by design); all have 3-4 within 25.
4. No contrasting chest bases, no cellars.
5. River/pond ice vs open water at crossings not checked.
6. East plateau (y 41): path search allowed 5-block drops.

## Open questions for the owner
- 256 or 288 border?
- Is the plaza at (-9,-3) the centre?
- Pad radius 20 or 40?
- Keep the long diagonal north rail line?
