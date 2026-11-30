# Race - map audit against the Clouds 2 bar

Read-only audit. No code, config or map data was changed. Images are in `previews/audit/`. Imported maps were read with `python -I` as data only. Nothing was run in game: every "would work" below is a design judgement, and the ones that depend on Paper boat behaviour are marked **[test in game]**.

## 1. What makes Clouds 2 work (the bar)

Source: `plugins/McmAceRace/worlds/clouds2.yml`, `WorldRace.java` (lines ~190-270), the research READMEs.

| Clouds 2 trait | How it is done | What Race needs |
|---|---|---|
| Forced route | 3 laps; ordered waypoint boxes: entering waypoint j without the next one = "MISSED CHECKPOINT", back to the last checkpoint. The yaml only has 2 big boxes; the real forcing is geometry plus ~595 yellow checkpoint pads that call `checkpoint` | Boat maps have only distance (nothing enforces order). Elytra maps need the gate-plane test in `RACE_FEATURES.md` |
| Direction always obvious | 595 arrow pads that keep the map makers' own facings (route list is only a fallback for 2 lone pads); 22-point route | Boats: lane geometry carries the direction, but it is weak on 160-200 block straights. Add per-player glow / arrow signage |
| Pads read at a glance | One colour per meaning: yellow = checkpoint + trident, lime shulker = launch (A 1.22, B/C/D 1.12, E/F 1.02), orange shulker = jump/speed, green terracotta = slow | Same: one block = one meaning, never reused |
| Boost rings | While gliding, velocity = look x 2.2, 40-tick (2 s) per-ring cooldown (`r.rings.put(i, tick+40)`), firework particles and sound | Same idea for boats (section 3), with the direction taken from the lane, not the boat |
| Banks | Command banks switch on only near the player (`bank-range 150`) | Not needed |
| Respawn | `setCheckpoint` only when on the ground at a waypoint, so a respawn always lands on solid ground | Boat checkpoints already spawn a fresh boat; elytra respawn needs the "air respawn" option |

Clouds 2 is a 3-lap race of about 7 minutes. Race rounds are 1-1.5 minutes (`round-seconds: 300`, time skip when half have finished). So Race maps must reach the same density of "something happens" in much less time. That means an event every 8-10 s, not every 20-30 s.

## 2. Engine findings that affect every map (verified in code)

1. **Checkpoints are optional.** `RaceGame.featureStep` only does `if (c.order() > r.checkpoint && through(trigger))`. Skipping one just means a worse respawn. Nothing is mandatory or ordered. Finish is `line` only. Boat maps are protected only by geometry.
2. **A mover hit sends the racer to the last checkpoint** ("was flattened by..."), even for a boat. On a boat map with a checkpoint every ~300 blocks that costs 10-15 s per hit. This is too harsh for "more moving traps". Hits need a soft mode: shove, spin, slow (section 4).
3. **Mover types** are `PENDULUM`, `ROTOR`, `SLIDER` only, with `axis` 'x' or 'z'. There is no horizontal (y-axis) sweep, no velocity zone, no gust ring. Only `solid` sliders collide physically (invisible barrier blocks, placed only into air that is not occupied).
4. **Telegraphs that exist:** pendulum whoosh at the bottom, rotor grind per quarter turn, slider glows red for the last 20 ticks and plays a piston sound. Sounds are heard only within 28 blocks. Toggles have `indicators` that warn 1 s ahead.
5. **Imported maps have no off-lane protection.** `looplake_inner` and `rainforest_run` define no `hazard-regions` or `hazard-blocks`. Only `void-y` and `play-bounds` apply. The lane is packed ice at y 0 with grass at y 0 beside it, so a boat can leave the ice without any penalty (it just slows).
6. **No imported map declares `movers`, `toggles`, `traps` or a `course:` block.** Loop Lake and Rainforest are pure scenery plus 4 checkpoints, 4 boat stands, 11 / 4 coin kerbs. The Hylur maps have only 2 pendulums each plus the old checkpoint/refill/bonus keys.
7. **Finish volume vs speed:** goal region grown by 1 each way, so about 5 deep. Blue ice boats reach 3-3.5 blocks per tick, so tunnelling past the finish is not a problem for boats. It is a risk to test for elytra at 3.5 b/tick.

## 3. Rating summary (Clouds 2 = 10)

Scores are for the current state of each map (rubric: route forcing / direction / checkpoints / obstacles / pacing / length / finish, each 0-10, then a weighted overall).

| Map | Force | Dir. | Chkpt | Obstacles | Pacing | Length | Finish | **Overall** |
|---|---|---|---|---|---|---|---|---|
| Frozen Canal (boat, built-in) | 7 | 8 | 5 | 3 | 5 | 6 | 3 (climb, being removed) | **5.5** |
| Loop Lake Inner (boat) | 6 | 5 | 4 | 0 | 3 | 6 | 6 | **3.5** |
| Rainforest Canopy Sprint (boat) | 6 | 6 | 4 | 0 | 3 | 6 | 6 | **3.5** |
| Kite Festival (elytra, built-in) | 5 | 6 | 2 | 4 | 5 | 6 | 6 | **4.5** |
| Hylur North Arc (elytra, parked) | 3 | 4 | 3 | 2 | 4 | 6 | 5 | **3.5** |
| Hylur Ribcage (elytra, parked) | 3 | 4 | 3 | 2 | 4 | 6 | 5 | **3.5** |

## 4. Boats: how obstacles can be built (applies to all three boat maps)

Facts to build on (Paper 1.21.1):
- Boats are solid-collision vehicles. They collide with full blocks, barrier blocks and other boats. Display entities and interaction entities do not stop a boat. So a "visible but non-solid" obstacle needs either invisible barrier blocks under it (the existing `solid` slider) or a hit test (the existing `hit`).
- Boat speed: packed ice about 40 b/s, blue ice about 70 b/s. The two validators measure an average of 23-26 b/s on Frozen Canal, which has many turns.
- Setting `boat.setVelocity(...)` on the racer's boat server-side is the easy way to make a push. The rider's client mostly follows, but it can rubber-band. **[test in game]** Fallback for speed: real blue-ice strips (needs nothing new). Fallback for slowing: slush/soul-sand toggle frames (already used on the Blue Mile).
- Water lanes: the Rainforest and Loop Lake lanes are ice, but a block toggle to water (boat grip drops, speed falls) gives a cheap "slow patch".

**Engine additions (shared, in priority order)**
1. `hit-mode` on a mover/zone: `KILL` (as now) / `SHOVE` (set boat velocity away, about 0.6 b/tick, plus 20 ticks of damped speed, a bell/anvil sound) / `SLOW` (multiply horizontal speed by 0.5 for 1.5 s). Boats should default to SHOVE.
2. `zones: [{box, push: [x,y,z] | along-lane, cooldown}]` for boost rings / gust gates (Clouds 2 style, with the 2 s cooldown). Direction = lane tangent stored with the zone, not boat yaw. Never reverse a boat.
3. `ROTOR` about 'y' (a horizontal sweeping arm), solid optional.
4. Per-player next-checkpoint glow plus ordered mandatory checkpoints with a "MISSED CHECKPOINT - follow the course" title, like `WorldRace`.
5. Off-lane guard for imported maps: either a hazard-region fence along the banks or "boat not over ice/water for 2 s = back to the lane".

**Moving-obstacle catalogue.** Each has: build, telegraph. Counts per map are below, and sizes assume the lane widths listed per map.

| # | Obstacle | Build | Telegraph | Fits |
|---|---|---|---|---|
| A | **Shutter chicane**: pairs of 2-wide ice slabs slide out from alternate banks, closing about 70% of the lane, open 2 s / move 1 s / closed 1.5 s, the two sides in opposite phase | Existing `SLIDER` with `withSolid()` (display plus barrier blocks). Walls get a red/white stripe | Existing: glows red 1 s before extending plus piston sound. Add a lantern on the bank side that flashes | all three |
| B | **Rolling logs / ice floes crossing**: a 2x2 floe or log runs bank to bank across the lane on a loop, 2 per section out of phase | Long-travel `SLIDER` (dx 10-14), display of a log/ice block, hit test (SHOVE), no barrier | A visible gap in the bank with a launch ramp, a "creak" sound 1.5 s before each run, bank trees shake with leaf particles | Loop Lake, Rainforest |
| C | **Paddle-wheel gate**: a 3-4 bladed wheel across the lane (axis along the lane), blades sweep the lane at boat height, 2-2.5 s between blades | Existing `ROTOR` with x/z axis (axis = lane direction), solid optional. Wheel in orange/oak stripes | Grind per quarter turn (existing) plus the blade tips painted red; place a gust ring just before it so the gap is "a risky gap with a push" | Rainforest, Loop Lake, Frozen Canal basin |
| D | **Crusher pair**: two panels close from both banks and always leave a 3-wide slot, open 3 s | Two `SLIDER`s, `solid` | Red glow last 1 s plus a pressure-plate stripe on the ice before it | Frozen Canal, Loop Lake hairpins |
| E | **Sweeping bar on a centre post (roundabout)**: a 5-block bar turning in the horizontal plane, boats pass either side, 6 s per turn | New `ROTOR` about 'y', hit test SHOVE | The bar is bigger than any other prop and striped; sound each quarter turn | wide sections only: Rainforest (13 wide), Frozen Canal basin |
| F | **Falling ice / timber**: a log or icicle drops across the lane after a trigger just upstream, blocks the middle 3 blocks for 2 s, then lifts | Existing `Trap` (`falling`, `delayTicks`, `restoreTicks`, warn/drop sounds) | Cracking sound and a dark shadow disc on the ice (display) 1 s before, a crack particle on the bridge or branch | Frozen Canal bridges, Rainforest canopy |
| G | **Gust ring (boost) before a gap**: round ring above the lane, boat passing through gets velocity = lane direction x 1.4 with a 2 s cooldown; the narrow or risky line sits right behind it | New `zones` | Ring of end-rod particles plus a glowing frame; the same ring colour on every map | everywhere, one per obstacle |
| H | **Swing gate / portcullis toggle**: a gate that opens 3 s / shut 1.5 s over one half of the lane | Existing `Toggle` (frames + indicators), as the Frozen Canal causeway lock gate | Indicator blocks warn 1 s early (existing) | Frozen Canal, Rainforest |
| I | **Ferry barge**: a moored barge crosses the full lane on a rope, slowly (6 s each way), with a gap behind it | Long `SLIDER`, solid, display | Rope line along the water, a bell on departure | Frozen Canal basin, Loop Lake |
| J | **Melting ice / slush strip**: a strip of lane toggles packed ice -> slush (or water) for 2 s every 7 s, slowing boats | Existing `Toggle` | Existing: indicators 1 s before; the colour change is the message | Frozen Canal (Blue Mile has one), Rainforest |
| K | **Whirl / cross-current zone**: a box that pushes boats sideways towards a bank in a slow oscillation | New `zones` with a side push, SLOW cap | Swirl particles (bubble column / cloud), banner stripe | Rainforest, Loop Lake |

Rules for every obstacle: it must leave a legal line (a gap of at least 3 blocks or a timing window of at least 1.5 s), it must be visible from at least 40 blocks, and the SHOVE result must never leave a boat stuck against a bank.

## 5. Per-map audit

### 5.1 Frozen Canal (boat, built-in, `FrozenCanal.java` / `CanalCourse.java`)
Images: `frozen_canal_top.png`, `frozen_canal_iso.png`, `frozen_canal_start.png`.

**What is there.** About 1,117 blocks of centre line (1,089 on the fast line), 12 named segments (Grid Straight 88, Mill Hairpin 49, Weavers' Chicane 142, Cellar Hairpin 47, Cellar Steps 63, Fish Market split 165, Brewery Bend 43, Blue Mile 168, Bell Switchbacks 87, Tannery Sweeper 154, Lantern Bend 35, Barge Basin + finish 76). 7 bridges, 3-block quay walls (boats cannot leave, players cannot climb out), downhill only. One genuine route choice (the raised causeway versus the walled ring: fast saves about 12%).

**Route forcing and skips: 7/10.** Walls make it airtight (validator: no trap cells, no reachable town cells outside the finish zone). The only way to cut is the intended causeway. But no checkpoint is mandatory, so the lock gate and causeway are the only "ordered" things.

**Direction: 8/10.** Walled canal, bridges as landmarks, tall lantern tree visible from the start (10 of 10 spawn eyes see it). It is the best of the six.

**Checkpoints / respawn: 5/10.** 5 checkpoints plus 2 boat depots over 1,117 blocks is about one per 220 blocks (about 9 s of racing). A hit by the pendulum costs a long stretch. Checkpoints should come every 120-150 blocks on a boat map and be mandatory and glowing.

**Obstacles: 3/10.** One pendulum (Blue Mile), the causeway lock gate (3 s / 1.5 s), the Blue Mile slush strip, 6 coin regions. Fine for a first build, thin against the owner's "more moving traps". The validator's `longest featureless stretch` is 178 blocks (ending at x 124, z 198) on the safe line and 165 on the fast line. That is a 7 s dead run, and the stretch is the Tannery Sweeper to Barge Basin.

**Pacing: 5/10.** Strong start (hairpin 88 blocks in), weak middle (Blue Mile 168 and Tannery 154 are both long single-feature runs).

**Length: 6/10.** Boat time is 47 s (safe) / 41 s (fast); the median is estimated at 89 s with crowding. Clouds 2 laps are 2-2.5 min each, so this is short, but the Race round is meant to be short.

**Finish: 3/10 today.** The 51-block on-foot climb (Dock Stairs, jetty, rink pen) adds 8-10 s of non-boating and mixes modes. The main session is removing it. After removal the finish should be a boat-straight line across the dock (the goal row is already there) with a clear last 40 blocks.

**Top 3 fixes**
1. Add 7-8 moving obstacles (below), and give boats the SHOVE/SLOW hit mode instead of back-to-checkpoint.
2. Make 8-9 ordered, glowing checkpoints (mandatory) about every 120-140 blocks, with the existing depots kept.
3. Cut the two dead 160-180 block runs (Blue Mile east end and Tannery Sweeper to Barge Basin) with an obstacle each; end the course on a boat line with a last boost ring and no stairs.

**Obstacle plan (position by centre-line `s`)**
1. s about 70-80 (Grid Straight, after the two footbridges): **G** gust ring plus **A** shutter pair: boats enter the first hairpin already at speed.
2. s about 160-210 (Weavers' Chicane): **B** log crossing in the middle of the S: the chicane already makes people hold the inside line, the log punishes the inside.
3. s about 330-385 (Cellar Steps): **J** slush on the second step, only on the inside line. Telegraph: colour change of the ice plus a lamp.
4. s about 420-520 (Fish Market ring side): **I** a ferry barge crossing the walled ring (the causeway side is untouched, so the 30% route choice stays; the ring side gets the traffic, the causeway side keeps the lock gate).
5. s about 640 (Blue Mile, between the 2 arch bridges at s632 and s682): **C** paddle wheel on the blue-ice stripe, with a **G** ring in front of it: the fast line gets a wheel plus a ring, the safe line gets the packed-ice edges.
6. s about 720-760 (Blue Mile east end, the 165-block dead stretch): **F** icicle drop from the s732 bridge, triggered by the boat's lane position.
7. s about 800-850 (Bell Switchbacks): **D** crusher in the first hairpin, **A** in the second, opposite phases.
8. s about 920-1000 (Tannery Sweeper): **B** two floes, 4 s apart.
9. s about 1050-1100 (Barge Basin): moored barges stay as slalom gates; add **E** a bar on a centre post in the basin before the finish arch, plus a last **G** ring through the finish straight. The final 40 blocks stay clear.

### 5.2 Loop Lake: Inner Circuit (boat, imported)
Images: `looplake_inner_top.png`, `looplake_inner_top_annotated.png` (start, finish, checkpoints, 11 coin kerbs and a 50-block grid), `looplake_inner_obstacle_plan.png`, `looplake_pov_start.png`, `looplake_pov_mark1..4.png`.

**Measured.** About 1,530 blocks on the centre line (the map note), packed ice at y 0, average lane about 10 wide (about 15,000 lane cells), narrowest half width 2.0 (4 blocks), flat (no drops), 4 checkpoints plus boat stands, no movers or toggles. Start strip is on the east end of a 2-lane straight (start lane z 392-398), the finish is in the second lane (z 381-389, x 70). A one-block spruce leaf and trapdoor divider at z 390 separates them.

**Route forcing: 6/10.** A flood fill of the ice lanes from the start to the finish gives 1,644 blocks of path, and the closest approach between distant stretches is the 2-3 block wide divider (and nothing else within 24 blocks). So the lanes cannot be cheated on ice. The divider is the single point of failure: one block thick, leaves plus trapdoor. Replace it by a 2-3 thick stone wall and verify it cannot be driven through with the boats stuck at 40 b/s. Boats can leave the ice onto the grass edge freely (no hazard region); how slow a boat is on grass should be tested, as shortcuts across the narrow isthmus between the long west leg and the central loop would be the first thing players try. **[test in game]**

**Direction: 5/10.** Lane is clear, but there is no signage: grass, flowers and trees on both sides, coin kerbs are the only markers, and the first 160 blocks are a dead-straight 7-wide lane heading west. The view from the start (`looplake_pov_start.png`) is a plain ice lane with trees. Corners are unmarked.

**Checkpoints: 4/10.** 4 checkpoints about 300 blocks apart, optional, no glow.

**Obstacles: 0/10.** None. The owner's ask: harder, more moving traps.

**Pacing: 3/10.** Dead stretches: the start straight (160 blocks, z 395, x 150 to -10), the long north leg (x about -92, z 330 down to 165, about 170 blocks, with one small kink), the east return along z 330 (about 100 blocks). That is about 430 of 1,530 blocks with no feature. Good corners exist: the bottom S-bend near CP1, the far-west hairpin at CP2, the top arc, the right-hand hairpin loop.

**Length: 6/10.** About 60 s at 25 b/s average; fine.

**Finish: 6/10.** The finish is a clean straight on the north lane (x 70). It sits 70 blocks west of the start, which is confusing: the start lane and the finish lane are side by side. The goal-row facing is correct for approach from the west, but a racer sees the start line, the divider and a finish gate in the same view. Move the finish gate or colour it clearly (checkered arch, lights) and add a signed 'FINISH' ring.

**Top 3 fixes**
1. Add 8-10 moving obstacles (plan below) and the SHOVE hit mode: the owner wants it harder.
2. Mandatory, ordered, glowing checkpoints every 120-150 blocks (about 10, up from 4), plus a lane-side fence or hazard region so grass cuts cannot be used.
3. Break the three dead stretches (start straight, north leg, east return) with obstacles, and put a boost ring before each major one.

**Obstacle plan (numbers are on `looplake_inner_obstacle_plan.png`; world x,z)**
1. (60, 395), start straight after 90 blocks: **A** alternating half-lane shutter pair (the lane is 7 wide, so each shutter is 4 wide; the gap is 3), **G** ring before it. First thing that happens at about 6 s.
2. (-35, 432), bottom S-bend: **B** floe crossing the apex, the lane is 7-8 wide so the floe is 2 wide.
3. (-120, 420), west arm: **C** paddle wheel plus a **G** ring in front.
4. (-205, 402), far-west hairpin: **D** crusher pair at the apex. The inside line is the shortest but is the one the crusher closes first (the narrow gap is the risk).
5. (-92, 300), north leg start: **A** shutters at two spacings, 30 blocks apart.
6. (-92, 235), north leg middle: **I** ferry barge or **B** log crossing, plus a **F** falling timber from the trees on the west bank.
7. (-60, 136), top arc: **E** a sweeping bar at the apex or a pendulum under a gantry.
8. (62, 246), east S: **D** crusher pair.
9. (120, 270), east hairpin loop: **J** slush on the inside, plus **C** a wheel on the exit.
10. (70, 333), return straight: **K** cross-current patch, then a clean run, a final **G** ring, and the finish.

### 5.3 Rainforest: Canopy Sprint (boat, imported)
Images: `rainforest_run_top.png`, `rainforest_run_top_annotated.png`, `rainforest_run_obstacle_plan.png`, `rain_pov_start.png`, `rain_pov_mark1..4.png`.

**Measured.** About 1,488 blocks of centre line, wide lane (about 13 blocks on average, 19,198 lane cells, narrowest half width 3.0), blue ice and packed ice at y 0, red/pink terracotta kerbs on both sides (a readable edge), arched lamp posts along the straights, 4 checkpoints, 4 coin kerbs, no movers. Start at top-left (-247, 27) going east; the track runs south-east, then south along x 190-250, then west along the bottom to the finish at (-232, 632). A side boardwalk spur beside the start (z 55-75) is scenery.

**Route forcing: 6/10.** No two distant stretches come within 24 blocks (flood fill: path 1,744 blocks to the finish; no gaps). The lane is wide and the forest is dense, so cutting through the forest is not a realistic line; the only unprotected route is off-ice grass (same caveat as Loop Lake). Terracotta kerbs show where the lane ends but do not stop a boat.

**Direction: 6/10.** Best readability of the imported maps (red kerbs on both sides, lamp posts mark the straights, `rain_pov_start.png`). On the long diagonal and the long east straight there are no markers other than lamps, and corners are unmarked.

**Checkpoints: 4/10.** Same as Loop Lake: 4, about 300 apart, optional, no glow.

**Obstacles: 0/10.** None.

**Pacing: 3/10.** Dead stretches: the diagonal from (-150, 45) to (10, 120), the long east leg (x 190-250, z 330-520, about 190 blocks nearly straight), the bottom run (x 200 to 100). That is about 500 blocks with nothing. Good moments: the tight S near (30-60, 520-560), where the half width is 3.

**Length: 6/10.** About 60 s on ice; the width means a leader and the pack never interact: more reason for obstacles that sit in the middle.

**Finish: 6/10.** Clean bottom-left run, finish row at x -232. The last 60 blocks are a plain bend with no marker; add an arch and a ring.

**Top 3 fixes**
1. 10 moving obstacles, with the rainforest theme (timber fall, rolling logs, vines, waterwheel, mossy crushers); the wide lane suits the sweeping bar and floe crossings.
2. Fill the long east leg and the diagonal with a rhythm: one thing every 25-30 blocks. Mandatory glowing checkpoints every ~130 blocks (about 11), with a boat depot at each.
3. Off-lane guard, plus a speed gust ring through the narrow S at (38, 545) so the 6-wide gap is a reward, not a trap.

**Obstacle plan (numbers on `rainforest_run_obstacle_plan.png`)**
1. (-130, 42): **C** paddle wheel out of the first bend, the lane is wide enough for a 2 s window; **G** ring first.
2. (-40, 80), diagonal: **A** log shutters at 2 spacings (alternate banks).
3. (20, 150), after CP1: **E** a centre-post bar, the lane is 13 wide, so the bar leaves 3.5 on each side.
4. (10, 215), kink: **B** logs crossing from bank to bank, 4 s cycle.
5. (60, 262): **F** timber fall from the canopy: a log drops across the middle (telegraph: leaves shake, creak, shadow disc).
6. (175, 315), after CP2: **D** mossy crusher pair.
7. (215, 420), the dead leg: **K** cross-current, then **B** floes, then **A** shutters 40 blocks apart (3 beats in 190 blocks).
8. (246, 540), south-east corner: **C** wheel on the inside kerb.
9. (130, 598), bottom run: **H** log portcullis over half the lane plus **J** slush on the other half (choose a lane).
10. (38, 545), tight S, half width 3: **G** ring then **D** crusher (never fully closed). The last gate before the open bottom run to the finish.

### 5.4 Kite Festival (elytra, built-in)
> **Superseded by `KITE_VS_TSF_AUDIT.md` (v3 rebuild: rock canyon, 15/9/3 openings, chambers + arches, hazard lid, boost rings, 11 air checkpoints, finish arch). The text below describes the v2 map.**

Images: `kite_festival_top.png`, `kite_festival_iso.png`, `kite_festival_start.png`. Sources: README, `KiteFestival.java`.

**What is there.** A folded canyon: 4 straight legs and 3 hairpins, about 1,430 blocks of centre line, 29 gates (square frames in three tiers: lime safe 9-11, orange fast 5-7, red needle 4x4 or 5x5), mast rows, tubes, ledges, 16 rockets and no refills. Expert times 43 s (fast) to 61 s (safe); median estimate 85 s.

**Route forcing: 5/10.** The canyon walls and 76 hazard boxes outside them are a strong corridor, but the gates are not mandatory: you can fly past a gate and lose nothing (that is exactly what `RACE_FEATURES.md` asks to fix). Ledges and landing are a way to skip the flight.

**Direction: 6/10.** One canyon, can not get lost; but nothing says which of three side-by-side openings is next. The top view shows a clear folded line.

**Checkpoints: 2/10.** The README says the runtime had no checkpoint hook; there are none on the flight. Crashes send the racer back to the start strip.

**Obstacles: 4/10.** Mast rows, tubes, a punching-era ledge system. No moving things.

**Pacing: 5/10.** Good variety (14 segments) but long straight legs.

**Length: 6/10.** 85 s median.

**Finish: 6/10.** Finish frame 15x15, a hedge choke and a pen with decoys left from TGTTOS. Remove the decoys and the choke.

**Top 3 fixes**
1. Round rings, no three-squares-in-a-row: one big ring on the main line with the ring tiers as boost (big x1.6, medium x2.2, small x2.8), optional small ring off the main line; delete the line coins.
2. Mandatory gates (swept plane test) plus glowing next-gate highlight and corridor return-to-checkpoint, 8 checkpoints (one per 180 blocks), air respawn.
3. Rocket floor and gate boost (nobody stranded, per `RACE_FEATURES.md`); replace the ledges and hedge choke with a clean finish ring.

### 5.5 and 5.6 Hylur North Arc and Hylur Ribcage (elytra, imported, parked)
Images: `hylur_northarc_top.png`, `hylur_ribcage_top.png`, `hylur_northarc_pov_start.png`, `hylur_ribcage_pov_start.png`.

**What is there.** 14-15 ring stations over about 1,100-1,200 blocks, each station with mint (easy), orange (medium) and red (hard) round rings side by side. The POV render shows exactly that cluster (`hylur_ribcage_pov_start.png`: three adjacent rings in mint, orange and red). The map.yml has 4 checkpoints, 4-5 refills, 14-20 bonus regions, and 2 pendulums; there is no `course:` section, so the mandatory-gate design in `RACE_FEATURES.md` is not applied. The top-down view is not informative: the course is a thin ring trail through a forest of enormous trees, so there is no ground reference.

**Rating (both).** Route forcing 3 (no gate enforcement and no corridor), direction 4 (the rings are visible but three clusters per station compete), checkpoints 3, obstacles 2 (2 pendulums), pacing 4, length 6 (37-43 s expert), finish 5 (goal row of hay and moss in the forest). At the start, the view in my render is blocked by a tree trunk; I aimed the camera by the start yaw, so this should be checked in game. **[test in game]**

**Top 3 fixes (when unparked).**
1. Convert each ring station to one main ring plus an optional small ring off-line, with the boost tiers (x1.6 / x2.2 / x2.8): the three side-by-side rings go.
2. Mandatory ordered rings, glow, and a corridor, plus `course:` data (the builder `racecourse.py` already writes it).
3. Replace the line coins and bonus regions with boost; keep refills as the "floor" rule.

## 6. Shared engine versus per map

**Shared Race engine (build once, all maps use it)**
- Mandatory ordered checkpoints with "MISSED CHECKPOINT" and per-player next-checkpoint glow (boats and elytra).
- Mover hit-mode (KILL/SHOVE/SLOW), y-axis ROTOR, `zones` (boost ring / gust / cross-current) with a 2 s cooldown, using the lane tangent as the push direction.
- Off-lane guard for imported maps (hazard fence or "off the lane for 2 s").
- Elytra: swept gate-plane test, rocket floor, gate boost, corridor death, air respawn, ring boost tiers (x1.6 / 2.2 / 2.8), round-ring frames, per-player highlight.
- One ring/pad legend: one colour per meaning on every map (boost ring = one colour; slow = another).
- Remove line coins and the TGTTOS leftovers (decoys, chicken/hay finish for boat maps, "whack" HUD texts).
- A per-map section list so the HUD can say "Section 4/12".

**Per map**
- Obstacle placement, phase and timing, theming (logs for Rainforest, ice floes for Loop Lake and Frozen Canal).
- Checkpoint positions and boat depots.
- Lane geometry fixes (divider wall at Loop Lake, off-lane fence lines), finish arch and last-40-blocks clean run.
- Elytra ring positions and sizes.

## 7. Suggested order

1. Engine: hit-mode, zones, mandatory checkpoints, off-lane guard.
2. Frozen Canal (after the climb comes out): 8-9 obstacles, 8-9 checkpoints.
3. Rainforest and Loop Lake: 10 obstacles each and checkpoints.
4. Kite Festival: ring conversion and mandatory gates.
5. Hylur maps (parked).

## 8. Images (all in `previews/audit/`)

- `looplake_inner_obstacle_plan.png`, `rainforest_run_obstacle_plan.png` (numbered obstacle positions, 50-block grid, checkpoints, start/finish)
- `looplake_inner_top_annotated.png`, `rainforest_run_top_annotated.png`
- `looplake_pov_start.png`, `looplake_pov_mark2.png`, `rain_pov_start.png`, `rain_pov_mark2.png` (rider's-eye)
- `frozen_canal_top.png`, `frozen_canal_start.png`, `frozen_canal_iso.png`
- `kite_festival_top.png`, `kite_festival_iso.png`, `kite_festival_start.png`
- `hylur_ribcage_pov_start.png`, `hylur_northarc_pov_start.png`, `hylur_*_top.png`

## 9. Caveats

- Scores are judgement; no map was driven in game. Times quoted for Frozen Canal and Kite are from the project's own validators; for Loop Lake and Rainforest they are estimates (length / assumed 25 b/s).
- Lane widths for the imported boat maps are estimated from lane area divided by length and from the maps' own notes (narrowest half width 2.0 and 3.0), not a per-cell measurement.
- Boat behaviour claims (velocity push, grass slowdown, barrier collisions) are untested and marked.
- The view of the Hylur starts is aimed from the map.yml start yaw; the tree trunk in the way may be a camera artefact.
