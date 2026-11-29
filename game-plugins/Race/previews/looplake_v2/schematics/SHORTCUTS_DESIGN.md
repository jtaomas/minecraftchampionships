# Loop Lake: shortcut forks (design for critique, nothing built)

Mario Kart idea on a boat map: one shared course, 2 laps. At forks you choose: **H = hard** (the existing track, shortest, trapped), **M = medium**, **E = easy** (longer, smooth, almost no traps). No speed boosts on boats. Difficulty = distance versus danger.

The revision 1 files are kept next to these as `*_rev1.png`, `balance_rev1.json`, `SHORTCUTS_DESIGN_rev1.md` for comparison. Tools: `game-plugins/Race/tools/looplake_v2/` (`ll_forks.py` geometry + boat speed model, `ll_select.py` fork set -> `rev2_forks.json`, `ll_arcs.py` route search, `ll_plan.py`, `ll_closeups.py`, `ll_balance.py`, `ll_rider.py`, `ll_wheel.py` + `ll_wheelsim.py`).

## Revision 2 (2026-11-29)

### What changed (your decisions applied)
1. **Easy = 1.75x the hard cut** (was about 2x), on all four forks (1.74 to 1.75). Hard cuts got nastier: 3 to 8 traps each, with a falling timber (kill) on every cut, and the hit cost raised to **slow-factor 0.90 for 50 ticks** (map.yml tuning only): slow 2.5 s, shove 3.1 s, kill 6.0 s (engine defaults would be 1.4 / 2.1 / 6.0 s).
2. **Easy is smooth.** Every easy detour is rebuilt from scratch as straights plus circular arcs of **one radius** (R 24 to 33), a 19 wide lane, no props, no hairpin, no zig-zag. The length comes from big sweeping bends, not wiggles. The old craggy detours (F1's meander especially) are gone. All twistiness and every trap sit on H.
3. **Signage:** big letters **H / M / E** on the banner over every lane at every split (plus the colours). **Easy sits in the middle bay.** See "Layout" below for why it cannot be done as a single row H / E / M, and what I did instead.
4. **Paddle wheel gate:** own schematic `05_paddle_wheel_gate.png`. Short answer: rev 1's four-blade wheel was practically impossible (0 % safe window except scraping the wall); rev 2 is two slow paddles with a bank slot and signal lamps, safe window 1.8 s of every 4 s.
5. Checkpoints stay mandatory and reset each lap, track wider, decorations moved inwards: unchanged.

Two things changed that you did not ask for, because the geometry forced them (details under open questions):
* **Old F5 (east hairpin) is dropped as a fork.** No smooth 1.75x detour fits inside the island there. It stays as ordinary shared course.
* **No medium line is drawn anywhere in rev 2.** With easy at 1.75x on R 24+ arcs there is no room left for a distinct third line on the short cuts, and a medium that only fits at R 14 is slower than the easy line (see below). The H / M letters and the second gantry are designed and shown for forks that have one.

### The four forks (lengths are drawn centre-line blocks from split gantry to rejoin ring)
| Fork | Where | Hard | Medium | Easy | Easy minus hard, clean | Easy shape |
|---|---|---|---|---|---|---|
| F1 Pine loop | bottom S-bend, section starts on the straight before it | 240 | - | 419 (1.75x) | +3.6 s | tall "n" loop through the pine block, R 33, on land |
| F2 Bay corner | west arm corner | 165 | - | 288 (1.75x) | +4.3 s | out over the bay and back, R 31, 52 % on an ice causeway |
| F3 West leg | north leg, west side | 90 | - | 157 (1.74x) | +3.6 s | bump out over the lake, R 24, 40 % causeway |
| F4 Top arc | top edge | 140 | - | 244 (1.74x) | +3.8 s | wide S through the island interior, R 26, on land |

The map note's 1,530 is x1.09 of the drawn hard line (the image line is smoothed), so scale the hard numbers by 1.09 to compare with the old note; the easy arcs are exact. A hard lap is 1,526 drawn blocks, an all-easy lap 1,999. Fork windows are disjoint with shared course between them (F1 to F2 155 blocks, F2 to F3 50, F3 to F4 30). The shared checkpoints sit in those gaps; F3 to F4 is the tight one.

Hard cut radius, for the record: F1's S-bend is R 14 (genuinely technical). F2 to F4 are the existing gentle curves (R 38 to 51), *wider* than the easy arcs, so they get **built chicanes** (island pairs forcing a +-5 block slalom, R about 12): F2 three, F3 one, F4 three. That is what makes H technical there, as you wanted.

### Trap list per hard cut (in driving order; letter, hit mode)
Trap table: S shutter chicane (slow), L rolling log (shove), T falling timber (**kill**, back to the in-branch checkpoint), C crusher pair (shove), B sweeping boom (shove), P paddle wheel (shove).
* **F1 (8 traps):** S, L, C, T, P, B, L, T. Two kills.
* **F2 (4 traps + 3 chicanes):** S, P, T, C.
* **F3 (3 traps + 1 chicane):** L, T, B.
* **F4 (8 traps + 3 chicanes):** S, L, C, T, P, B, L, T. Two kills.
Easy lanes: no traps. Placement along each cut is in `02_fork_closeups.png`.

### Time balance (model: vanilla boat constants, the rest is assumption; `balance.json`)
Per-fork clean times (ideal line, no traps): F1 hard 13.5 s / easy 17.1 s; F2 7.8 / 12.1; F3 3.7 / 7.3; F4 7.1 / 11.0. The hard F1 S-bend is slow (17 b/s average, R 14); the easy arcs run at 22 to 25 b/s.

| 2 laps (+5 s start) | clean (ideal line, no hits) | skilled | decent | novice |
|---|---|---|---|---|
| always hard | 2:44.7 (lap 1:19.8) | **3:05.0** | 3:39.9 | 4:36.3 |
| always easy | 3:15.4 (lap 1:35.2) | 3:18.3 | 3:25.5 | **3:33.2** |
| best picks | | H H H H = 3:05.0 | **E H H E = 3:23.6** (lap 1:39.3) | E E E E = 3:33.2 |

* Skilled: all hard is fastest, by 13 s over all easy.
* Decent: mixes (easy on F1 and F4 where the cuts are long and trapped, hard on F2 and F3); 3:24, inside your 3 to 4 minutes. At F2 and F3 hard beats easy by only 0.3 and 0.7 s expected, so those are real coin-flips for him.
* Novice: loses about 30 s a lap to traps on hard, takes easy everywhere and is 3:33, only 10 s behind the decent player (not hopeless), but 4:36 if he insists on hard.
Model inputs (all in `ll_balance.py`, change freely): per-skill line efficiency (skilled 0.97/0.98/0.99 on hard/medium/easy, decent 0.92/0.94/0.96, novice 0.84/0.88/0.93), chance per trap 8 % / 20 % / 40 % times a trap weight, clean-pass delay 0.05 / 0.18 / 0.40 s per trap, 0.7 s per chicane. These are guesses until someone drives it.

### Layout: H / M / E over every lane, easy in the middle
Letters: every banner carries a big white-on-colour letter (E on green, H on red/white chevrons, M on orange/black), same colours on floor chevrons, poles and kerbs at every fork. `04_rider_fork_two_way.png` and `04_rider_fork_three_way.png` show it.

* **Two lanes (all four forks):** one gantry over a wide plaza. The **centre bay is E**: widest (19), straight on, no props, and its banner is the biggest. **H is the narrow side bay** (12 wide) on the side the hard line leaves to, with hazard panels visible. E looks like "the road", H looks like the shortcut. This is geometrically fine because only two lanes exist.
* **Three lanes (where a medium exists):** a literal row H / E / M with E in the middle is **impossible without lanes crossing**. If the lanes never cross, the middle one is enclosed by the other two, so it cannot also be the longest unless it zig-zags (which you ruled out). What I did instead (drawn): **gantry 1 = E in the centre bay plus one side bay marked "H M"** (the shortcuts); **gantry 2, about 25 blocks further inside the shortcut = H | M**. So E is always the centre bay and every lane has its own letter. The alternative (option B, not drawn): keep one row H / E / M and make E and M swap sides in a 35 wide weave basin right after the gantry. That puts boats on crossing paths at a shallow angle: only sane if boat collisions are off or you accept bumps.
Gantry 1 stands about 8 blocks before the split point, so with a second gantry the two are about 25 blocks apart.

### Paddle wheel gate (`05_paddle_wheel_gate.png`: top view, side view, timing strip, numbers)
Plain words: it is a bar with a paddle on each end, turning slowly in the middle of a 12 wide lane. You never go through the middle (the hub is there). You go past **along one of the banks**, in the moment the bar is lined up with the lane, so both banks are open. When the bar is across the lane it is closed.
* **Numbers:** 2 paddles, radius 5.2 (the lane is 12, so 0.8 free at each bank, too narrow for a boat), one turn per 8 s (45 degrees per second, tip speed 4.1 b/s), a gap every 4 s, paddle foot 0.3 above the ice so a boat cannot slide under, top 2.6, 1 thick, hub post in the middle.
* **Aim line:** boat centre 4.8 blocks from the hub (about 1 block off the wall; floor chevrons mark both banks). Only 4.0 blocks of that line are inside the disc, so a boat at 28 b/s is in the danger zone 0.19 s (0.27 s at 20 b/s). Whole disc (impossible, hub): 0.42 s.
* **Window:** open 1.8 s out of every 4 s at 28 b/s (45 %), 1.7 s at 20 b/s (42 %). Aim wider (3.8 from the hub) and it shrinks to 1.1 s; mid-lane is 0 %. The window is open while the bar is within about 40 degrees of the lane direction and recurs twice per turn.
* **Telegraph:** two lamp posts 30 blocks before the hub show what the gate will look like when you arrive (about 1 s at cruise): green open, amber for the last 0.5 s, red closed. The wheel is visible from about 60 blocks. Each paddle tip glows and ticks 1 s before it crosses the lane axis (the engine's rotor telegraph).
* **You cannot wait on ice**, so you adjust arrival by about 0.3 s over the last 30 blocks (lift, or take a wider line first). Brake with S as a last resort.
* **Hit:** shove only (about 3.1 s lost with the new tuning, 40 tick grace), never a kill; the bank walls are smooth so the shove slides you along them.
* **Did the timing work?** Revision 1's wheel (four blades, 5 s per turn) gives a **0 % safe window** on every line through a 10 block disc at cruise speed except one scraping the wall (20 %): a 1.4 wide boat plus the blade is wider than any gap it can reach in time. So I changed it: fewer blades (4 to 2), slower (5 s to 8 s), wider gaps (a half turn instead of a quarter), a bank slot instead of a hole through the middle, plus lamps. Engine: `rotor` mover, period 160 ticks, two blade boxes, shove hit; the lamps are a small extension (open/closed state from the rotor phase).

### Open questions
1. **Dropped F5 and no medium anywhere.** OK? To bring a medium back I would have to shorten easy to about 1.5x on that fork (more room, medium R 20+) or accept a medium at R 14 that is no faster than easy (F3 candidate: 127 blocks in 7.3 s, same as easy's 157 in 7.3 s). Your note said F3's medium as drawn was fine; its geometry no longer exists because the easy detour moved to the lake.
2. **Causeways.** F2's easy is 52 % over the bay (about 150 blocks) and F3's 40 % over the lake (about 63 blocks): an ice causeway in the original bridge style. OK? (Everything stays inside the imported map area.)
3. **Radius.** F3 (R 24) and F4 (R 26) are below the R 30 I wanted: short cuts need tighter arcs for 1.75x. Accept, or lower the ratio to about 1.5x on those two for R 30+.
4. **Built chicanes** on F2 to F4 hard cuts (the existing curves are too gentle to be "technical"): OK?
5. **Single-row H / E / M with a weave** (option B) instead of the two-gantry layout?
6. **Boat collisions** between players: on or off? It decides how nasty the merge rings and any weave would be.
7. **Respawn** (unchanged question): alternates inside each branch (proposed) or back at the shared checkpoint before the fork?
8. Whether the paddle wheel lamps are acceptable as a custom engine feature, or the wheel should rely on the glow and tick only (window is the same, it is just harder to read).
Note: a commit made by someone else on this repo (`5a3d218`) already contains an early draft of `05_paddle_wheel_gate.png` and my scratch logs; I did not commit anything.

## Still valid from revision 1

### Checkpoints with branches
- Shared checkpoints on the shared course after every rejoin (about 12 blocks past the ring) and about every 140 blocks of shared course.
- Each branch gets alternates of the same order: one inside the branch (about 25 to 30 blocks after the split) so a hit on the cut respawns inside that branch and you do not re-choose, and one at its midpoint. Any alternate of the next order satisfies it. The plan image shows the midpoint ones.
- Order stays mandatory and resets each lap; skipping to a later order gives MISSED CHECKPOINT. The per-player glow shows all alternates of your next order.

### Code state (engine)
Builds (mvn exit 0 before the pivot; Python files since). Done: laps, mandatory ordered checkpoints with per-player glow, hit modes kill/shove/slow, lane guard, ItemDisplay movers with interpolation and a generic telegraph, y-axis rotor, map.yml keys (`laps`, `course`, `checkpoints[].gate`, `movers[].hit/parts/...`, `lane-guard`). Not run in any server yet. Dropped by the pivot: the boost zone must not be used; `kind: slow` zones are still useful for slush. Untouched: the map data, the generator, the pack in the live folder.

### Engine changes the branches need
1. Checkpoint alternates: `checkpoints: [{order, gates: [{gate, spawn, branch}]}]`; remember which gate you passed, respawn at that gate's spawn; glow all alternates of the next order.
2. Fork metadata: `forks: [{id, entry-gate, rejoin-gate, lines}]` for the HUD and stats; optional line-taken counter.
3. Lane guard memory is per branch already.
4. Remove or ban boost on boat maps (validator), keep the slow zone.
5. Wrong-way / reverse detection at forks: mandatory order covers skipping, a "no reverse" gate at each rejoin covers re-entering.
6. New for rev 2: signal lamps for the paddle wheel (state from the rotor phase), and the hit tuning in map.yml (slow-factor 0.90, 50 ticks).

## Images (viewing order)
1. `01_lap_plan.png` - the lap, four forks, H / E lines with lengths, big letters at every split, checkpoints, white dashes = causeway.
2. `02_fork_closeups.png` - the four forks: easy arcs, traps and chicanes on the hard cut, gantry with E in the centre bay, checkpoints.
3. `03_time_balance.png` - hit costs, per-fork and per-lap times for three skill levels (numbers in `balance.json`).
4. `04_rider_fork_two_way.png`, `04_rider_fork_three_way.png` - rider's-eye mockups with the letters and easy in the middle.
5. `05_paddle_wheel_gate.png` - the paddle wheel gate.
Also kept: `../obstacle_concept_sheet.png` (trap models and textures; its paddle-wheel card still shows four blades and a boost pad, both superseded).
