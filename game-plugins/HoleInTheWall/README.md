# Hole in the Wall (`hitw`)

Plugin `McmHoleInTheWall` for MinecraftMondayCore. Start it with `/mcm play hitw`.
Built to play like **MCC event Hole in the Wall** (audit and plan: `PLAN_MCC_HITW.md`; wall list: `WALLS.md`).

## Rules
- **3 rounds, no time limit** (owner 2026-12-01; MCC is 3:00). Everyone spawns on MCC's Classic platform in the void world `mcc_hitw`: a 12x12 octagonal ring
  (grey tiles, black rims) with a hole in the middle. Teams stand together around the ring; no pads.
- Slime walls with piston caps (5 high, 14 wide = the deck plus one block each side) slide in from the North, East,
  South and West. Their holes are MCC Island's own diagrams (8 official map sets, 207 walls, one pool). owner 2026-12-15:
  each wall is picked by chance around a target difficulty rating that rises over the round (hard walls can come early,
  just rarely); the wall speed rises on the same curve. See `WALL_ALGORITHM.md`. Some holes you walk through, some are
  raised slots you jump into (some with ladders).
- If a wall reaches you and you are not inside a hole, it pushes you off. Falling below the platform knocks you out
  and you spectate (kept around the arena). Late joiners spectate the running round and play from the next one.
- Living players glow and pass through each other. Nobody can hit anybody.
- **Ramp** (owner 2026-12-15): over 3:00 the target wall rating climbs 3 -> 8 and the speed 3.3 -> 8 blocks/s, then the
  speed keeps creeping up. The sidebar shows MCC difficulty names spread evenly over the ramp (Easy 0:00 ... Extreme
  2:34, Crazy Extreme from 3:00). Chat says `⚠ Wall difficulty increased!` each time the target passes a whole rating
  point and `⚠ Wall speed increased!` every +2 blocks/s, like MCC. One wall at a time (single-wall mode).
- **Platform shrinking!** at 0:30 and 1:00: the inner floor turns red and goes 3 s later (the hole grows from the
  inside out, like MCC's Classic platform).
- **Wall types**: Standard (and Sike, if switched on) from the start; one new type at 0:30, 1:40 and 2:20, announced
  with a big `Wall Type appearing:` title and a chat line with what it does. Its first wall comes right after.
  Random per round from: Ender, Frozen, Morph, Returning, Sprint, Sideswipe, Trick, Warp (Waltz and Sike are off by
  default: `wall-types.waltz` / `wall-types.sike` in config.yml). Walls all look the same, like MCC.
- A round ends only when one team (or one player) is left; the top bar shows the difficulty instead of a clock (`round-seconds: 0`; set it to 180 for MCC's 3:00). Then `Round Over!` and
  `NEXT ROUND IN` (20 s break + 10 s `Starting in` countdown on the restored platform).

## Scoring (MCC values, base x1.0; the core applies the event multiplier)
- +2 every time another player falls while you are still standing.
- +2 per wall survived (every wall that reached the platform and is gone while you stand), paid in one line
  "You received X coins from dodging N walls this round." when you fall or the round ends.
- Each round: 1st 100, 2nd 70, 3rd 30. Everyone still standing at the end shares 1st (they split the sum of the
  places they cover); players knocked out in the same tick tie too.

## Config (`plugins/McmHoleInTheWall/config.yml`, re-read at every game start)
- `rounds`, `round-seconds`, `countdown-seconds`, `between-rounds-seconds`.
- `wall-sets`: MCC diagram sets (`Classic`, `Fishbowl`, `Highrise`).
- `wall-types.<type>`: switch every type on/off. **Waltz and Sike ship off** (owner); the MCC Island types (Rush,
  Sandwich, Dance, Vengeful) are off because MCC events do not have them.
- `wall-mix`: how often a wall is special / Sike / stacked (MCC does not publish this).
- `difficulty.*` and `speed-ramp.*` (the wall difficulty / speed curve, `WALL_ALGORITHM.md`), `wall-sets`,
  `schedule.steps` (multi-wall mode only: gaps, double / triple chances), `schedule.new-wall-type-seconds`, `schedule.shrink-seconds`,
  `schedule.shrink-warning-seconds`.
- `visuals.sideswipe-hint` (the "SIDESWIPE -> your LEFT" title): on (owner 2026-12-01; MCC has none).
- `visuals.type-caps` (coloured caps per type), `visuals.announce-incoming` (action bar per wall): off, MCC shows neither.
- `players.glow` (on), `players.ghosts` (the old see-through look, off).
- `debug-walls: true` logs every wall's pattern and types.

## Arena look and wall ratings

- The platform sits in an MCC-style box with a coloured NORTH / EAST / SOUTH / WEST letter bay on each side (`HitwEnclosure.java`, cosmetic only, never inside a wall path; research in `research_nesw.md`).
- `WALL_RATINGS.md` / `src/main/resources/wall_ratings.yml`: difficulty 1-10 for every wall pattern (the wall picker uses it, `WALL_ALGORITHM.md`).

## Known limitations
- Exact MCC wall speeds, launch gaps and double-wall rules are not public; `schedule.steps` holds our estimates
  around the moments MCC footage shows (see `PLAN_MCC_HITW.md`).
- Walls are real blocks moved one cell per step, not smooth display entities; the push is a small teleport plus
  velocity. Collision is only checked when a wall steps.
- Sideswipe jumps a quarter turn (with a sweep effect) instead of visibly rotating.
- Only the Classic platform and a plain void arena (no themed MCC maps).
- The sidebar shows `Rounds: 1/3`, not MCC's per-player `[2nd] [8th] [/]` row.
- Players who disconnect count as eliminated for placement, but nobody gets "outlived" coins for them.

## Admin testing
- `/mcm skipwait` ends the start countdown, the break between rounds, or the results screen.
- `/mcm skip` ends the round being played (survivors share 1st).
- `/mcm fast on`: countdowns and the break are at most 1 s. The round length is not shortened.
