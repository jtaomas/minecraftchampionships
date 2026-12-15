# How Hole in the Wall picks its walls (owner 2026-12-15)

Code: `WallPicker.java` (the pick), `WallCurve.java` (the curve), `HoleInTheWallGame.spawnWave()` (calls it),
`Wall.carve()` (unchanged safety: re-rolls a wall that cannot be passed on the shrunken platform). Test:
`src/test/java/com/mcm/games/hitw/WallPickerTest.java`. Settings: `difficulty:` and `speed-ramp:` in `config.yml`.

## In plain words

- There are no Easy / Medium / Difficult / Extreme wall lists any more. Every wall from every map set in `wall-sets`
  is in **one pool** (207 walls by default), and every wall has a difficulty rating from 1 to 10 (`WALL_RATINGS.md`).
- Each round has a **target rating**. It starts at **3** at GO and climbs in a straight line to **8** at **3:00**,
  then stays there.
- For every wall the game asks "how close is your rating to the target?". Close walls get a big chance, far walls a
  small one. The chance falls off like a bell curve (spread 1.3 rating points), but every wall always keeps a small
  **long-shot** chance. So in the first 30 seconds about **1 wall in 35 is a 9 or 10**, and after 2:30 about
  **1 wall in 70 is a 1-3**. Hard walls early are possible, just rare; they get more likely as the round goes on.
- The **wall speed** rides the same curve: 3.3 blocks/s at GO, 8 blocks/s at 3:00 (the old ramp had 7.8 there), then it
  keeps creeping up by 1.5 blocks/s per minute so a round still ends. A hard wall at full speed is harder than its rating
  says, so the target is lowered by up to **half a point** as the walls get fast (target 7.5 at 3:00 instead of 8).
- **No repeats:** the wall you just had never comes straight back. A wall you saw recently keeps only a small part of
  its chance (10% two walls later), and that cut fades out over the next 80 walls. This memory runs for the **whole
  game**, so round 2 does not open with round 1's walls (same first wall: about 1% of the time).
- Every game uses its own random seed (shown in the console with `debug-walls: true`), so a test can replay it exactly.
- Chat: "Wall difficulty increased!" each time the target passes a whole point (0:36, 1:12, 1:48, 2:24, 3:00);
  "Wall speed increased!" every +2 blocks/s, as before. The sidebar names (Easy ... Crazy Extreme) are spread evenly
  over the 3:00 ramp.

## Simulated distribution (default settings)

From `WallPickerTest` (2000 games x 3 rounds of 4:00, single-wall mode with no gap: the next wall launches as soon as
the last one is past the platform; ~77 walls per 4:00 round). Each row: the share (%) of walls with each rating in that
part of the round. Target and speed are at the middle of the bucket.

| Time | Target | Speed (blocks/s) | Mean | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 9-10 | 1-3 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 0:00-0:30 | 3.4 | 3.7 | **4.27** | 0.6 | 3.5 | 25.0 | 38.9 | 17.3 | 7.5 | 3.5 | 0.9 | 2.5 | 0.4 | 2.8% | 29.1% |
| 0:30-1:00 | 4.1 | 4.5 | **4.68** | 0.3 | 1.6 | 14.9 | 35.4 | 24.4 | 13.9 | 6.3 | 0.9 | 2.0 | 0.3 | 2.3% | 16.7% |
| 1:00-1:30 | 4.9 | 5.3 | **5.20** | 0.1 | 0.6 | 7.5 | 25.7 | 26.3 | 23.3 | 12.6 | 1.5 | 2.1 | 0.3 | 2.4% | 8.2% |
| 1:30-2:00 | 5.6 | 6.0 | **5.77** | 0.1 | 0.3 | 3.4 | 14.8 | 22.1 | 29.1 | 23.6 | 3.4 | 3.0 | 0.3 | 3.3% | 3.8% |
| 2:00-2:30 | 6.4 | 6.8 | **6.36** | 0.1 | 0.2 | 1.6 | 7.0 | 14.3 | 27.6 | 35.3 | 7.0 | 6.5 | 0.4 | 6.9% | 1.9% |
| 2:30-3:00 | 7.1 | 7.6 | **6.92** | 0.1 | 0.2 | 1.1 | 3.3 | 7.6 | 21.0 | 39.2 | 11.6 | 15.1 | 0.8 | 15.9% | 1.4% |
| 3:00-4:00 | 7.4 | 8.8 | **7.10** | 0.1 | 0.2 | 1.1 | 2.9 | 6.1 | 18.5 | 37.4 | 13.0 | 19.5 | 1.1 | 20.6% | 1.5% |

Other numbers from the same run: 0 back-to-back repeats; the round opens with the same wall as the round before 1.1%
of the time; of the first 5 walls of a round, 0.26 on average were also among the first 5 of the round before; a 4:00
round of ~77 walls has ~6 walls that come a second time.

Why the mean starts above 3 and ends below 7.5: the pool has few walls rated 1-3 (30) or 10 (5), so the bell is
lopsided at both ends. Rating 8 is thin too (18 walls), so late rounds lean on 7s and 9s.

## Settings (`config.yml`)

| Key | Default | What it does |
|---|---|---|
| `wall-sets` | Classic, Fishbowl, Highrise, Beach, Medieval, Ice Palace, Rink, Labwallatory | Map sets in the pool |
| `difficulty.ramp-seconds` | 180 | Time for the target and the speed to reach their end values |
| `difficulty.curve-power` | 1.0 | 1 = straight line; 2 = easy for longer, then steep; 0.5 = climbs early |
| `difficulty.start-rating` | 3.0 | Target at GO |
| `difficulty.end-rating` | 8.0 | Target at the end of the ramp |
| `difficulty.spread` | 1.3 | Width of the bell (rating points). Bigger = more mixed walls |
| `difficulty.long-shot` | 0.05 | Weight every wall keeps (a wall on target has 1.05). Raise for more surprises |
| `difficulty.speed-relief` | 0.5 | Rating points off the target at full speed (up to twice that past it) |
| `difficulty.repeat-penalty` | 0.9 | Chance cut for a wall seen 2 walls ago (the last wall is always excluded) |
| `difficulty.repeat-memory` | 80 | Walls over which that cut fades to nothing (kept across rounds) |
| `difficulty.unrated-rating` | 6 | Rating for a wall missing from `wall_ratings.yml` (logged as a warning) |
| `speed-ramp.enabled` | true | false = every wall at the start speed |
| `speed-ramp.start-blocks-per-second` | 3.3 | Speed at GO |
| `speed-ramp.end-blocks-per-second` | 8.0 | Speed at the end of the ramp |
| `speed-ramp.increase-per-second` | 0.025 | Speed increase after the ramp (was the whole-round increase) |
| `speed-ramp.max-blocks-per-second` | 40 | Ceiling |

The weight of a wall is `exp(-(rating - target)^2 / (2 * spread^2)) + long-shot`, multiplied by
`1 - repeat-penalty * (1 - (age - 1) / repeat-memory)` if it was played `age` walls ago (age <= memory), and 0 for the
wall just played. `target = start + (end - start) * p - speed-relief * clamp((speed - speedStart) / (speedEnd - speedStart), 0, 2)`
with `p = (t / ramp-seconds) ^ curve-power` (capped at 1).

`schedule.steps` now only holds the multi-wall chances (gap / double / triple; used with `single-wall.enabled: false`).
Old step keys `walls`, `speed` and `name` are ignored, so an older config still loads.

## Wall sets in the pool

All nine sets in `WallPatterns` are 14 x 5 cells, exactly our wall (12-wide deck plus one lane each side), and use the
same cells as Classic (slime, piston cap, air, ladder), so every set fits 1:1 (checked in code: every row is 14 wide,
5 rows, no other block). In by default: **Classic 22 (21 played), Fishbowl 24, Highrise 25, Beach 26, Medieval 19,
Ice Palace 22, Rink 20, Labwallatory 50 = 207 walls.** Left out:

- **Dojo (32 walls)**: fits, but its diagrams are community designs, not MCC's; the owner left it out on 2026-12-07
  (live config). Add `Dojo` to `wall-sets` to play them.
- **Classic D7**: no lane on the deck can be passed at all, so it is left out of the pool (it used to be drawn and
  re-rolled).

Every pool wall has a rating; none uses the unrated default today.
