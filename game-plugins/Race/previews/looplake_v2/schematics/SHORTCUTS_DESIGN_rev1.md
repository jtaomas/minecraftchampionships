# Loop Lake: shortcut forks (design for critique, nothing built)

Owner direction: no speed boosts on boat maps. Difficulty = distance versus danger (Mario Kart): the hard line is the shortest and full of traps, the easy line is about double the length with almost none. One shared main course with shortcut forks that come up again and again, so every fork is a fresh choice. 2 laps, looping back into the start.

All images are in this folder. Tools that made them: `game-plugins/Race/tools/looplake_v2/ll_*.py` (`ll_forks.py` geometry and speed model, `ll_plan.py`, `ll_closeups.py`, `ll_balance.py`, `ll_rider.py`).

## Images (viewing order)
1. `01_lap_plan.png` - whole lap on the island: the existing track is HARD (red), five forks, MEDIUM (orange) and EASY (green) detours with lengths, checkpoints.
2. `02_fork_closeups.png` - four forks of four kinds (F1 two-way, F2 three-way, F3 medium rejoins halfway, F5 three-way with a bay causeway): traps on the cut, detour shape, rejoin ring, gantry signage, checkpoints.
3. `03_time_balance.png` - per-fork and per-lap times, hit costs, break-even hit counts (numbers in `balance.json`).
4. `04_rider_fork_two_way.png`, `04_rider_fork_three_way.png` - rider's-eye mockups of what you see before the split.
Also kept: `../obstacle_concept_sheet.png` (trap models and textures).

## The five forks
| Fork | Where (hard section) | Kind | Hard | Medium | Easy |
|---|---|---|---|---|---|
| F1 | bottom S-bend | two-way | 195 | - | 346 |
| F2 | west arm | three-way, three lanes from one gantry | 147 | 169 | 279 |
| F3 | north leg (the 170 block dead stretch) | medium shares the first half of the hard cut, peels off at the midpoint, rejoins with easy | 119 | 239 | 279 |
| F4 | top arc to east S | two-way | 130 | - | 251 |
| F5 | east hairpin | three-way, easy = new ice causeway over the bay | 174 | 226 | 382 |

Lengths are centre-line blocks scaled to the map note's 1,530 (the images label the smoothed line, about 8% shorter; the detour lines are hand-placed waypoints on free land, F5 easy and the west edge of F2 easy cross the bay, which needs a causeway built in the bridge style). Hard forks add up to about 770 of the 1,530. A hard lap is about 1,590 blocks with the loop back, an all-medium lap about 1,780 and an all-easy lap about 2,360.

## Time balance (model; the boat constants are vanilla, the rest is assumption)
Boat on packed ice: acceleration 0.04 b/tick^2, friction 0.98 (39 b/s top), corner cap sqrt(0.04 R). A decent player drives 93% of the ideal.
- Lap clean: hard 1:18, medium 1:41, easy 2:32.
- 2 laps clean (+5 s start): hard 2:41, medium 3:27, easy 5:09. Decent player, all hard: 3:20; skilled 2:58; novice 3:48.
- One hit costs: engine defaults (x0.93 for 25 ticks) slow 1.4 s, shove 2.1 s, kill 6.0 s. With the proposed tuning (slow-factor 0.90 for 50 ticks) slow 2.5 s, shove 3.1 s, kill 6.0 s. A boat re-accelerates to cruise in about 1.5 s on ice, so hits are cheap by default.
- Easy costs 14-16 s more than a clean hard cut at every fork, but a decent player loses only about 4 s to hits on a cut. Break-even is 4.2-4.9 hits per cut. As drawn, nobody would ever pick easy. That is a problem to decide, not hide.

## Making "fair and balanced" true (levers, pick together)
1. Shrink the gap: easy about 1.5x length on wide gentle curves (my easy loops contain hairpins that make them slow), medium 1.2x. That puts the extra time near 6-8 s.
2. Raise what a hit costs: slow-factor 0.90 for 50 ticks (needs no engine change, only map.yml), plus more traps on the cut, not fewer. Kill stays rare (about 10% of hits).
3. Make skipping a trap impossible to cheat, so risk is real: islands and walls hold the lines apart.
Aim: skilled player picks hard everywhere, decent player mixes, novice takes medium/easy at the forks with the worst traps.

## Lap length and the 3-4 minute target
With the model: 2 laps all hard are 2:41 clean (decent 3:20), all easy 5:09. That is inside 3:00-4:00 only for decent players on mixed lines. If the owner wants a skilled all-hard run at 3:00+, add about 150 blocks of shared course (extra pass in the central block). If the gap shrinks per lever 1, the all-easy race drops to about 4:00, which is the upper bound. Recommendation: keep the lap, shrink the easy gap, re-run `ll_balance.py`.

## Checkpoints with branches
- Shared checkpoints on the shared course after every rejoin (about 12 blocks past the ring) and about every 140 blocks of shared course.
- Each branch gets alternates of the same order: a checkpoint inside the branch (about 25 blocks after the split) so a hit on the cut respawns inside that branch and you do not re-choose, and one at its midpoint. Any alternate of the next order satisfies it. The plan image shows only the midpoint ones.
- Order stays mandatory and resets each lap; skipping to a later order gives MISSED CHECKPOINT. The per-player glow shows all alternates of your next order, which also shows the choices.

## Signage language (repeated on every fork)
Gantry over the split with one banner per branch: red/white chevrons = hard, orange/black stripes = medium, lime = easy. Matching candy-cane poles, kerbs and floor chevrons in the branch colour, an island at the split, a white ring marks the rejoin. Hard lane is narrower with hazard panels visible from the gantry, easy lane is widest and curves away.

## Code state (engine)
Builds (mvn exit 0 before the pivot; Python files since). Done: laps, mandatory ordered checkpoints with per-player glow, hit modes kill/shove/slow, lane guard, ItemDisplay movers with interpolation and a generic telegraph, y-axis rotor, map.yml keys (`laps`, `course`, `checkpoints[].gate`, `movers[].hit/parts/...`, `lane-guard`). Not run in any server yet. Dropped by the pivot: the boost zone (`zones: kind: boost`) is in the engine but must not be used; `kind: slow` zones are still useful for slush. Untouched: the map data, the generator, the pack in the live folder.

## Engine changes the branches need
1. Checkpoint alternates: `checkpoints: [{order, gates: [{gate, spawn, branch}]}]`; remember which gate you passed, respawn at that gate's spawn; glow all alternates of the next order.
2. Fork metadata: `forks: [{id, entry-gate, rejoin-gate, lines}]` for the HUD (title "FORK 2: choose a line") and stats; optional line-taken counter.
3. Lane guard memory is per branch already (last good position), no change.
4. Remove or ban boost on boat maps (validator), keep the slow zone.
5. Wrong-way / reverse detection at forks (a boat turning round into the other branch): mandatory order covers skipping, a "no reverse" gate at each rejoin covers re-entering.

## Open questions for the owner
1. Easy at 2x length is never worth it with the model's hit costs. Shrink easy to about 1.5x, or keep 2x and make hits much heavier (kill-style on the hard cuts)?
2. "Medium rejoins halfway": did you mean medium peels off the hard cut at its midpoint (F3 as drawn), or medium rejoins the hard line halfway through an easy detour?
3. Is a causeway over the bay allowed for F5 easy (and the west side of F2 easy), or must every detour stay on land?
4. Respawn: alternates inside each branch (my proposal), or back at the shared checkpoint before the fork?
5. Race length: are 3:20 for a decent all-hard run and 5:00 for all-easy acceptable, or should the easy line be capped near 4:00?
6. Should the first lap of every player have the same forks open, or may some forks be lap-specific?
