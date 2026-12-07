# Loop Lake rev 5: skill-based hard cuts (2026-12-07)

Owner: the hard (red) cuts were "just random traps". In a boat you have almost no fine control, so dodging a shutter or
crusher that happens to be closing as you arrive is luck, not skill. Rev 5 removes every moving trap and builds static,
learnable driving challenges in the same footprint.

Generator: `game-plugins/Race/tools/looplake_v2/ll_skill.py` (the section table `SECTIONS` + `HARD_CPS`), called from `ll_run.py`.
Images: `*_overview.png` (whole hard cut) and one image per section, BEFORE left, AFTER right (pits dark, kerbs red/white,
blue ice, kill zones outlined white, red gates = hard checkpoints, yellow = shared). Rebuild them with
`python -I ll_rework_views.py <before_map_dir> <after_map_dir> <out_dir>`.

## 1. What makes ice-boat racing hard by skill (research summary)

This summary comes from general ice-boat racing practice (boat-racing servers, Mario-Kart-style boat maps) and vanilla
1.21 boat physics. No web pages were fetched for it.

- **The physics is consistent, so the difficulty can be too.** Slipperiness is 0.98 on packed ice, 0.989 on blue ice and
  0.6 on everything else (concrete, grass). A boat turns at a fixed rate, keeps sliding sideways in a turn and cannot climb
  even one block. The same input always gives the same line, so a map is hard by skill when it asks for a precise line, not
  good timing.
- **Things that make it hard by skill** (good maps use these):
  - **Narrow lines.** A 3-4 block lane with drop-offs on both sides, or a single-lane bridge. The boat is 1.4 wide, so 3
    wide is tight at speed and easy when slow.
  - **Hairpins and drift corners with a penalty on the outside.** If you carry too much speed, you slide wide and fall.
  - **Apex pits.** If you cut the corner, you drop. These force the textbook wide-in, late-apex line.
  - **Slaloms and offset gates.** The corridor switches sides, so you have to plan the line two gates ahead.
  - **S-bends and chicanes on a straight.** These stop full-throttle straight-lining.
  - **Blue-ice strips into a technical part.** Blue ice gives up to ~1.8x the speed of packed ice. It rewards a driver who
    can still place the boat and punishes one who can't brake. It also makes the hard route faster when driven well.
  - **Kerbs and run-off.** A slow, non-ice band before the drop. It reads as a coloured edge (the Clouds 2 standard) and
    forgives a small mistake: you lose speed, not the run.
  - **Drops between ice levels / a slower lower lane** need the route to climb back up, which a boat cannot do. Loop Lake
    is one flat ice level and the hard cut rejoins at the same level, so drops are not used here. They suit a downhill map
    such as Hylur Descent.
- **Things that make it hard by luck** (avoid these): moving blockers whose phase you cannot see from the approach
  (shutters, crushers, falling logs), rotating booms and paddles, and toggled floors on a timer. At boat speed you cannot
  adjust, so the result depends on when you arrived.

## 2. Loop Lake before rev 5

- There are 4 forks, each with an EASY lane (new, 19 wide, ~1.75x as long) and a HARD lane (the original track, ~8.5 wide).
- **There is no medium (orange) line on Loop Lake** and no lime/orange/red bonus tiers. The map.yml has no `bonus:`
  key, so **Loop Lake pays no section bonus coins**: coins come from finishing order only. Nothing was changed there.
- The hard cuts held 18 moving traps and 3 chicanes:

  | Fork | Before |
  |---|---|
  | F1 | shutter, log, crusher, timber, paddle wheel (with signal lamps), boom, log, timber |
  | F2 | shutter, paddle wheel, timber, crusher, plus 3 island chicanes |
  | F3 | log, timber, boom, plus 1 chicane |
  | F4 | 3 pits, a pinch gate, a shutter and a chicane (rev 3 had already turned it towards driving) |

  Every hit = back to the checkpoint.

## 3. The rework, per section

All hard index numbers are positions along the hard line (about 1 block each). A ribbon width is the ice you can drive
on; a kerb is 1 block on each pit side. Every pit is at least 2x2, because a boat rides over a 1-wide gap.

| Fork | Section | Where | What the driver has to do |
|---|---|---|---|
| F1 Pine loop | **HAIRPIN** | 158-184, sharp left (-8 deg/blk) | The old wide corner fan is cut to a real 6-wide hairpin round the line. Everything outside it, out to the old bank, is pit. Brake and turn in, or slide wide and drop. |
| | **SLALOM** | 189-235 | Lane widened to 12. Three 6-long one-sided pits alternate right / left / right, 12 blocks apart, each leaving a 4-wide corridor at the bank. (Owner review: more distance between pits; it was 7-long pits 8 apart. The blue run-in out of the hairpin was removed.) |
| | **NARROW** ledge | 240-265, top of the U | 4-wide ribbon, pits on both sides. The straight part (250-262) is blue ice. |
| | **NO CUT** apex pit | 270-293, right turn (+3 deg/blk) | Pit on the inside half. Cut the apex and you drop; drive the outer 6-wide half. |
| | **NEEDLE** | 298-318, straight | 3.5-wide blue-ice bridge, pits both sides, 16 long. |
| F2 Bay corner | **GATES** | 564-602, straight | Two 6-long pits, one on each side, 22 blocks apart, each leaving a 6-wide corridor. Each pit comes up to the centre line (1-block kerb), so the clean line only weaves ~3 blocks and keeps speed. A sloppy line rubs the kerb (slow) or drops. (Owner review: the first version, four 3.5-wide flick gates 11 apart with a blue run-in, could not be driven without losing all momentum.) |
| | **NARROW** ledge | 619-644, left bend | 3.5-wide ribbon through the bend, pits both sides. |
| F3 West leg | blue run-in | 762-774 | |
| | **S-BEND** weave | 776-800 | 4-wide ribbon weaving left - right - centre over the pits. The zone is pushed east, away from the easy lane (asymmetric widening, room on the easy side is only 4.2). |
| F4 Top arc | blue run-in | 884-899 | |
| | **NEEDLE** | 902-921 | 3.5-wide blue-ice bridge, pits both sides, 15 long. |
| | **SLALOM** | 924-943 | Two one-sided pits alternate in the plain lane, each leaving a 3.2-wide corridor. |

Every section starts and ends at the full lane width and rejoins the hard line before the next one. The rejoin plazas,
gantry/arrow positions, easy lanes and the shared course are untouched (a block diff of the shared course is 0).

**Readability (Clouds 2 standard).** Every pit edge that faces the ribbon has a red/white kerb. Pits are open, dark,
3-deep holes. Blue strips show the fast line. A labelled HARD arrow (SLALOM / NARROW / NO CUT / NEEDLE ...) stands
before each section, except where it would sit on top of a split arrow.

**Faster when driven well, survivable when driven carefully.** The hard cuts keep their length advantage: F1 240 vs 419
blocks, F2 165 vs 289, F3 90 vs 158, F4 140 vs 245. That is about 1.7-4 s at packed-ice speed. Driving all the sections
at ~60% speed costs about 1-2 s, so a careful clean hard run is still about level with or ahead of easy. One fall (back to
the last checkpoint) costs about the whole margin. So: a clean hard run beats easy, easy beats a hard run with a fall.
Every ribbon is at least 3 wide (offline sweep MIN_W 3.0 with a 1.4 boat: PASS).

## 4. How pits and falls are handled

- **Pit blocks.** Air at y 0, -1 and -2, with a blackstone floor at y -3. Pits are never opened over lake water: those cells
  become kerb (there were 0). The void/cave patrol keeps the pits (`keep`) and fills everything else.
- **Kill zone.** One static `slider` mover per section (frame yaw 0, a box per greedy rectangle of pit cells), with
  `hit: kill` and `ignore-immunity: true`, the same mechanism as the rev 3/4 F4 pits (owner #57: "takes too long to die").
- **The box sits only below the ice.** It runs from the pit floor up to 0.25 below the ice top (local y -4.0 .. -1.25).
  A racer in a boat on the ice sits at about y 0.59, and the 0.6 hit sphere reaches down to about 0. So a boat on the
  ribbon or the kerb, even overhanging the gap, is never touched. A boat that has sunk about 0.2 into the gap is killed at
  once. BoatGlide switches gravity on as soon as the floor under the boat drops away, so an unsupported boat really falls.
- **Respawn.** A kill sends the boat back to its last checkpoint. Each hard cut now has a hard checkpoint just before
  every section (F1 4, F2 2, F3 1, F4 2; the easy lane gets the same number of gates, evenly spaced). A fall costs one
  section, not the whole cut. Each hard gate spans the real free ice there, measured on the built blocks, so a widened or
  pushed zone cannot be driven round it.
- **Kerbs are not deadly.** Concrete is not in the lane-guard list. You get the usual 1.5 s to get back on the ice
  (slowed down), then the lane guard puts you back on the last good ice.

## 4b. Boat-physics check (owner review, 2026-12-07)

On ice the only sideways force on a boat is its own forward thrust: 0.04 blocks/tick^2 along the nose. Slipperiness 0.98
gives no grip, the yaw spin is not the limit, and a boat cannot climb. So a line of curvature k can be held up to about
v = sqrt(0.04 / k). For each section I took the taut-string line (the smoothest centre path that keeps the hull 0.7 off
every kerb / pit / bank) and computed its curvature. The packed-ice top speed is about 1.96 b/t (39 b/s).

| Section | Weave of the line | Tightest point: speed limit | Share of the section takeable above 1.8 b/t |
|---|---|---|---|
| F2 GATES, first version | 7.4 | 0.38 b/t (8 b/s) | 36% |
| **F2 GATES, now** | 3.0 | **0.93 b/t (19 b/s)** | 57% |
| F2 NARROW ledge (owner: "really good", the benchmark) | 1.5 | 0.95 b/t | 52% |
| F1 SLALOM, first version | 6.5 | 0.49 b/t | 2% |
| **F1 SLALOM, now** | 6.6 | **0.59 b/t** | 4% |
| F3 S-BEND (kept) | 4.8 | 0.41 b/t | 12% |
| F4 SLALOM (kept) | 4.3 | 0.43 b/t | 10% |

The new F2 GATES are now as drivable as the F2 ledge the owner liked: one brief lift at about half speed, no stop. The
first version needed you to drop to about a fifth of top speed. The F1 slalom stays the deliberately "big" one: you brake
for each pit, but the longer gaps give you more room (limit +20%). The curvature numbers come from a discretised line, so
they are an estimate, not a lap-time prediction. A closed-loop driver sim was also tried, but its crude steering was too
noisy to quote.

## 5. Checks run (offline; no server was started)

- `ll_run.py`: the build is reproducible (the baseline rebuild matched the committed blocks byte for byte after
  decompression). The void/cave patrol leaves 0 remaining.
- `ll_validate.py`:
  - Easy lanes: 0 no-ice.
  - Hard line (now the driven ribbon line): 8 no-ice samples, all at the pre-existing shared-course corner 1175-1182.
    That corner is unchanged (0 block diff) and was in the old report too.
  - 1158 designed pit columns: all have a floor and are open.
  - Ground check: 0 bad columns.
  - Checkpoint spawns: all 30 on clear ice.
- `ll_sweep.py`: all 4 easy lanes PASS.
  - Hard lane: connected, 0 blocked, but 1 sample flagged: F4 slalom at (22.0, 143.5), corridor 2.5 < 3.0.
  - The F4 blocks are identical to the earlier build that passed (0-cell diff). The flag is a resampling artefact of the
    moved racing line on a 3.3-wide corridor (the sweep counts the kerb as impassable; real width incl. kerb is 4.3).
    F4 was kept unchanged as the owner asked.
- map.yml loads with PyYAML: 21 orders, 10 static pit movers, no lamps, laps 1.
- Not run: the mineflayer bot tests (`bot_tests/`), because they need a test server. Worth running the `movers` and
  `respawn` stages before the event.

## 6. Other maps with the same random-trap difficulty

| Map | Random-trap difficulty | Suggested fix |
|---|---|---|
| **Frozen Canal** (`maps/b/FrozenCanal.java`) | The *Blue Mile pendulum* swings across the lane on a 70-tick period. The *causeway* and *quay* drop crushers (tier 2, hard line) are timed sliders. The *Blue Mile slush* toggle turns a 20-block stretch of the blue stripe to snow for 2 s every 7 s. All three are timing, not driving. | Replace them with static pits, kerbs, ledges and slaloms the same way. The causeways (the fast hard cuts) are natural NEEDLE / ledge candidates, and the Blue Mile is a natural blue-strip-into-chicane. |
| **Rainforest Run** (`imported/rainforest_run`) | The imported map.yml has no movers or toggles, and `bonus: []`. No random traps in the data I checked; the other agent is working on it. | Re-check after that agent's changes. |
| **Hylur North Arc / Ribcage** (elytra) | One timed *pendulum* each (tier 0, 55 deg swing, 70 ticks) across the flight line, plus orange/red bonus gates. Elytra rather than boat, but the same luck element. | A fixed obstacle with a narrow gap, or an offset ring pair, instead of the swing. |
| Hylur Boat / Descent / Grand Loop / Rings, TSF 1-4 | No movers. Already driving-only. | None needed. |
