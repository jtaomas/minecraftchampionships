# Hylur redesign: combined elytra race + combined boat race

## LOOP VERSION (2026-11-30, later): supersedes the sections below where they disagree

Both maps are now closed loops, built and staged (not live, not committed):

- `plugins/McmRace/_staged/hylur_boat/` ("Hylur Ice Run"), 625 k blocks. The south loop of ice ribbon B (y62), closed with a new 346-block ice link in B's own style (packed ice on sea lantern on gray glazed terracotta, smooth-stone/gray-concrete kerb, grass banks, dirt embankment). 1106 blocks per lap, **2 laps** (2.2 km), 9 checkpoints per lap, 28 chevrons sitting on the ice (`y: 1.03`). Local x -190..189. The north arc, east side and ribcage are no longer raced: boats cannot climb the y65 -> 62 steps of the ribbon. Preview `previews/hylur_redesign/hylur_boat_loop_top.png`.
- `plugins/McmRace/_staged/hylur_elytra/` ("Hylur"), 4.76 M blocks. One **4382-block loop**, 1 lap: finish ring F -> original rings 35-43 (the far-west start) -> North Arc -> bridge -> Ribcage -> 45, 42 -> a new west return leg through the canopy (planned by `plan_return.py`, crystal tower avoided) -> F. 69 rings + F (44 boost, 3 surge, 22 lift); 42 rings were rebuilt (moved, re-oriented to the flight line, or new) in the builder's sea-lantern style; ring 54 (the old "55 deg off" ring) is rebuilt on the 58 -> 48 dive line. No rockets: every ring is an AIR_BOOST zone (E1). Glide simulator (vanilla physics): **131 s per lap** for the scripted pilot, so ~2.3-2.7 min for players. Needs **`slot-span: 3`** (local x -552..551). Preview `previews/hylur_redesign/hylur_elytra_loop_top.png`.

Generators: `tools/hylur/build_boat.py`, `elytra_course.py` (ring list, kinds, lift tuning with `glide_sim.py`), `plan_return.py`, `build_elytra.py`. Engine pieces used (all opt-in per map.yml): `slot-span`, `air_boost` zones, checkpoint `air-speed` + exact air spawns + `ring` markers (next-ring highlight, no beam), `lap-ring`, `wrong-way-seconds`, `rockets`, `crash-kills`, `floor-kills`, `floor-safe`, `crash-ignore`, arrow `y`.

Private-server bot test (looplake_test, 25573): boat 2 laps -> 18 checkpoints + finish ("1st"); elytra 69 rings + finish ("1st", 2:56 by teleport), 68 air boosts fired, mid-air respawns land on the exact spawn facing the next ring with velocity 2.0 b/t along the yaw.

---

Earlier status (superseded): both maps built and staged as one-way races (2.41 M / 1.45 M blocks).

They replace the two 40 s slices `hylur_northarc` and `hylur_ribcage`. Retire those two from `imported/` when the staged maps are promoted; the owner decides when.

Source: "Hylur the fantasy forest" by QuanticsBuild (Tarmac.zip). The author allows **private use only**. Keep it off public servers and public videos.

Files:

| What | Where |
|---|---|
| Generators (re-runnable) | `game-plugins/Race/tools/hylur/` (`build_elytra.py`, `build_boat.py`, `hylur_common.py`, `render_top.py`) |
| Build summaries | `tools/hylur/out/*.json` |
| Previews | `previews/hylur_redesign/hylur_elytra_top.png`, `previews/hylur_redesign/hylur_boat_top.png` |
| Older two-map design sketches (superseded) | `previews/hylur_redesign/hylur_{northarc,ribcage}_route_{top,profile}.png` |

---

## 0. A hard engine limit that shaped both maps

An imported map must fit in **local x -290..290**: `ImportedMaps.MAX_ABS_X`. Slots sit 600 apart on x. Local z is not limited.

- The first elytra build used the full North Arc + Ribcage route (rings 33-66). It was about 1,050 blocks wide in x and was **rejected on load** ("1356751 blocks outside local x +-290").
- So the maps are now:
  - **Elytra:** rings 33-37 (world x 1060..1329, the far-west start of the North Arc) are dropped. The route keeps rings 38-66: 28 rings, about 2.35 km. Origin x is centred on it (world x 1615 = local 0).
  - **Boat:** the track is only about 500 wide, so it fits whole. Origin x is centred (world x 1461).
- Scenery beyond |local x| > 288 is cut off. You only notice it at the far east and west edges of the corridor, 100+ blocks from the line.

Getting the full 82-ring course or rings 33-37 back needs an engine change: a per-map slot width, or slots with 1,200 spacing.

---

## 1. hylur_elytra ("Hylur"): what was built

**Route.** It is point to point, not a loop.
- Start gantry (glass floor that drops 3 s after GO), then 28 of the original sea-lantern rings, then one big finish ring.
- Original ring numbers 38-47 are the North Arc: a high east swing, a dive to y82 over the lake, then a climb.
- 48-52 is the bridge: four rings at y125 heading north-east.
- 53-66 is the whole Ribcage: up to y184 on the east side, then a long descending run south to y78, and a last rise to the finish.
- About 2,354 blocks gate to finish. An estimated expert time is **70-85 s** with rockets; `round-seconds: 300`.

**Readability.**
- **Ring frames.** Every route ring has a 2-thick glowing frame (r+1.0 and r+1.9) around the original lantern ring.
  - Plain rings are `pearlescent_froglight` (white glow).
  - Every 3rd ring is a refill ring: a gold block + `ochre_froglight` frame, +2 rockets. This matches the engine's "Gold rings refill rockets" text.
- **Next ring highlight.** The engine already shows two glowing posts and a beam on your **next** checkpoint ring only (course markers).
- **Chevrons.** 38 block chevrons (`ochre_froglight`, 7 wide) hang 9-15 blocks under the middle of every leg of 40+ blocks and point to the next ring. Legs longer than 85 blocks get two.
- **Leftovers removed.** All 54 unused original rings near the corridor were stripped (sea lantern / glass in the ring tube). There are no hay pens and no visible platforms.
- **Finish ring.** It is 25 wide: three chequered black/white concrete rings (r 11.5-13.7) plus ochre dots. It sits 40 blocks past the last ring in a clear spot, and the lap line is set on it.

**Rules (existing engine only).**
- `course.mandatory`: every ring is an ordered checkpoint. Passing a later ring first gives "MISSED RING n" and a respawn at the last ring.
- **Respawn.** You respawn on an invisible 3x3 barrier pad 4-13 blocks past the ring and beside the flight line, facing the next ring. You get a fresh elytra kit.
- **Guard.** 523 hazard boxes (24-block cells) send you back to your last ring when:
  - you are more than 80 blocks off the line, or
  - you are 26+ blocks below the lowest line point nearby.

  `void-y -38`; play-bounds stay inside the slot.
- **Rockets.** 2 (kit) + 4 extra; refill rings give +2.

**Test (private server `looplake_test`, port 25573, mineflayer bots).**
- The map loads with no warnings ("Hylur, ELYTRA ... 2406891 blocks").
- The paste took 17.5 s wall (1.5 s work, max 15.4 ms/tick).
- The race starts and players get 6 rockets.
- Passing ring 1 logged "checkpoint order 1".
- Falling into the guard respawned the bot on the ring-1 pad: the bot stands on the invisible pad.
- Crossing ring 3 without ring 1/2 showed "MISSED RING 1" and a respawn.
- Bots cannot fly, so a full run to the finish ring was **not** tested.

**Known limitations (engine-side, not fixable in map data).**
1. The marker beam is drawn across each ring at gate y0+7.4, roughly mid-ring. You fly through a thin particle line; it is cosmetic.
2. The round intro text for any mandatory course ends with "Leaving the ice sends you back." It is wrong for elytra (`RaceGame` line ~471).
3. `MapFeatures` arrows render at a fixed local y, so they cannot point the way in the air. That is why block chevrons were used.
4. Respawn is standing on a pad, not mid-air gliding. CrashCheck (wall slam) is off for imported maps.
5. Ring 41 (route ring 4) is the builder's original turning ring. It sits about 55° to the flight line, so you enter it at an angle. Rings 46 and 50 are about 30°. They are kept as built.

## 2. hylur_boat ("Hylur Ice Run"): what was built

**Track.**
- The Hylur world has two separate packed-ice ribbons, about 14 wide:
  - **B:** north arc, east side, south loop; about 3.0 km.
  - **A:** west; about 1.8 km.
- They are about 400 blocks apart through giant trees, with no ice link. A link would mean carving a new 400-block channel through the builder's forest, so they were not joined.
- All other packed ice in the world is decorative rivers at other heights.
- hylur_boat is **ribbon B** as one race, which uses most of the world's north-south length.

**Layout.**
- **Start.** The grid sits on the apex of the north arc, at world about (1218-1246, 178), heading east.
  - The 280-block north-west stub before it is closed by a hedge behind the grid.
  - It has 48 boat seats, a glass barrier line that drops at GO, and a 40-block ice apron.
- **Track.** The ribbon steps down only (y65, then 64, 63, 62), so boats never meet a step up.
- **Finish.** A black/white chequered arch with the lap line, about 24 blocks before the ribbon end at world (1522, 1822). A hedge closes the end.
- **Distance.** About **2,714 blocks** start to finish. An estimated time is **80-100 s**; `round-seconds 330`.

**Readability and rules.**
- **Checkpoints.** 24 ordered checkpoints, one every 110 blocks: a glowing gate marker for your next one only. The respawn is on the centreline 4 blocks past the gate, facing along the track.
  - Skipping one gives "MISSED CHECKPOINT" and a respawn.
- **Arrows.** 68 MapFeatures chevron arrows, one every 40 blocks.
  - 9 are orange **TURN** arrows, used where the track bends more than 35° within the next 36 blocks.
  - The rest are white "plain" arrows. They hide per player once passed.
- **Lane guard.** `packed_ice, ice`: 1.5 s off the ice (2 s out of the boat) puts you back in a boat at your last checkpoint.
- **Hedges and kerbs.** 95 cells where side ice joins at track level got a 3-high `spruce_leaves` hedge. 283 cells where lower ice runs right beside the edge got a 1-high kerb, so you can't drop onto the lower decorative river; that ice would still count as "ice" for the lane guard.
- **Other.** Floating elytra rings inside the corridor are stripped (722 blocks). `boat-collision: false`, `laps: 1`.

**Test (same private server).**
- The map loads with no warnings ("Hylur Ice Run, BOAT ... 1453022 blocks").
- The paste took 3.3 s wall.
- The race starts with both bots seated in boats on the grid (local -242.5/-240, yaw -70).
- Teleporting a bot off the ice triggered "Stay on the ice - back on the lane" / "Out of your boat!", and the bot was put back in a boat.
- A full lap by bot was not driven.

**Known limitations.**
1. Arrows render at local y 1.03. The origin y is set so arrows sit on the y65 ice (the first ~800 blocks).
   - On the y64/63/62 stretches they float 1-3 blocks above the ice.
   - It is readable but not pretty. Fixing it needs per-arrow y in the engine.
2. Ribbon A (west, 1.8 km) is unused. It would make a good second boat map ("Hylur West") with the same generator, about 1 h work.

---

## 3. Target design (needs engine work): boost rings, air respawn, one loop

The owner asked for Ace Race Clouds 2 feel. That means:
- no rockets; every ring boosts
- boost types
- an air respawn that faces the next ring
- an obvious direction
- one big loop with a big finish ring

None of that exists for elytra in the Race engine yet. The `zoneStep` BOOST only moves vehicles. This is the spec.

**Ring types** (a frame of 2-thick glowing blocks, inner diameter about 13; the colour tells the type):

| Type | Frame | Effect on a gliding player crossing the ring plane within r |
|---|---|---|
| boost | cyan (`light_blue` glazed + sea lantern core) | velocity = look dir x 2.2 (as Clouds 2 `boost-strength 2.2`), pitch clamped to -30..+20 |
| surge | orange (`ochre_froglight`) | x 3.0, for long straights and the leg into the finish |
| lift | lime (`verdant_froglight`) | horizontal x 2.0 + vy +1.0, for climbs; 2-3 in a row up the Ribcage climb |
| finish | 25-wide chequered + gold dots | lap or finish |

- **Boost rules.** The ring triggers on a plane crossing (as in AceRace `checkRing`), not a sphere. There is a 40-tick cooldown per ring per player, a firework particle burst and the launch sound.
- **Next-ring highlight.** Only the next ring gets end-rod particles around its rim (`FeatureRuntime` per-player markers, replacing the beam). Faint guide particles run along the spline toward it, every 6 blocks, for 40 blocks.
- **Missed ring.** Flying past the next ring, or crossing a later ring, respawns you in the air:
  - at the last ring, 6 blocks behind it
  - gliding, facing the next ring
  - with that ring's boost applied
  - with 30 ticks of hazard immunity
- **Wrong way.** If your velocity is more than 120° from the next ring for 2 s, you get the "WRONG WAY" title. After 4 s you get the missed-ring respawn.
- **Crash.** CrashCheck turns on, but ring frames are exempt (the frame blocks are on an ignore list), so clipping a frame is not a crash.
- **Kit.** Elytra only, no rockets. Boosts are the only thrust, so ring spacing must be 45-80 blocks with mostly descending legs (Clouds 2 rings are 55-80 apart).

**Loop.** The current point-to-point route can close into one loop inside the 580-wide slot:
- Turn after Ribcage 66 back north along the west side, over the North Arc lake.
- Rejoin ring 38 at y172 through 6 new lift rings.
- That adds about 900 blocks, about 3.2 km per lap, which suits a 1-lap race.
- The big finish ring sits on the loop just before ring 38, so start and finish share it.

**Classes to change** (no code was changed):

| Class | Change |
|---|---|
| `RaceGame.zoneStep` / `featureStep` | Elytra boost on ring-plane crossing; air respawn (`placeAt` with velocity + gliding flag); wrong-way timer |
| `FeatureRuntime` | Per-player rim highlight + guide particles; per-arrow y (also fixes the boat arrows) |
| `ImportedMaps` + `MapFeatures` | Keys `rings: [{at:[x,y,z], normal, r, kind: boost/surge/lift}]`, `respawn: air`, `wrong-way-seconds`; allow BOOST for ELYTRA; optional slot width |
| `Kit` | `ELYTRA` without fireworks |
| `CrashCheck` | Allow on imported maps; ignore ring frame blocks |
| `RaceGame` intro text | Drop "Leaving the ice..." when there is no lane guard |

Once that exists, the generator needs only small changes. `build_elytra.py` would:
- write a `rings:` list instead of checkpoint gates and refills
- drop the barrier pads, extra rockets and refill gold frames
- colour the frames by kind

## 4. Alternatives

| # | Option | Pros | Cons | Effort |
|---|---|---|---|---|
| A | **Ship as staged now** (rockets + refills + checkpoints) | Ready; tested load/start/checkpoint/guard | Rocket-gated, not Clouds 2 feel; marker beam across rings | 0 (promote + playtest) |
| B | **Engine boost rings + air respawn on this route** (section 3) | Owner's target feel; reuses map | Engine work in Race; re-tune spacing (some legs 75-95 long) | 1.5-2 days engine + 0.5 day map |
| C | B + **closed loop** (+6 lift rings west side) | One big loop as asked | New ring placement needs in-game flying tests | +0.5-1 day |
| D | **Wider slot** to restore rings 33-37 / the full 82-ring course | Whole original course | 7.2 km is far too long; slot change touches every map's layout | 0.5 day engine; low value |
| E | **Hylur West boat map** from ribbon A | Second boat map from the same world | Licence still private-only | ~1 h |
| F | Own from-scratch elytra map in Ace Race style | No licence issue | Most work | 2-4 days |

**Recommendation.**
1. Promote both staged maps for private playtests now (A).
2. If the owner likes the route, do B + C: the engine boost-ring/air-respawn work, then regenerate.

The boat map needs only a real lap playtest; the arrow height on the y62-64 stretches is the only cosmetic issue.

## 5. Findings worth keeping

- **Gravity sign bug.** The glide simulator in the earlier audit (`hylur_glide_sim.py`) has the gravity term sign reversed (`vy += 0.08*(-1+0.75cos²pitch)` is correct). Its "about 50 s / about 8 rockets" figures are unreliable. The repo's `Glide.java` is correct.
- **The 580-wide slot limit** (section 0) applies to every future large import. Check it before building.
- **Bot testing.** Mineflayer bots reject long teleports into unloaded chunks ("moved too quickly"). For bot tests, first teleport onto a respawn pad and wait about 3 s, then do short hops.

## 6. Rebuild

Extract only `region/` from Tarmac.zip into its own empty folder with `python -I` (zipfile). The world is data only; nothing from it is executed. Then, from `game-plugins/Race/tools/hylur`:

```
python -E build_elytra.py <region_dir> ../../../../plugins/McmRace/_staged/hylur_elytra
python -E build_boat.py   <region_dir> <world_ice.npz> <trackB_centre.npz> ../../../../plugins/McmRace/_staged/hylur_boat
python -E render_top.py   ../../../../plugins/McmRace/_staged/hylur_boat ../../previews/hylur_redesign/hylur_boat_top.png
```

- `world_ice.npz` holds the top packed-ice y per world column, y 36..84.
- `trackB_centre.npz` is the ribbon-B centreline, sampled every 2 blocks.

Copies are kept in `tools/hylur/out/` (`world_ice.npz` as int16, `trackB_centre.npz`). They were first made in the session scratchpad. Regenerating them from scratch means:
1. a column scan of packed ice
2. a geodesic path along ribbon B, centred between the ice edges

`build_boat.py` documents its inputs.
