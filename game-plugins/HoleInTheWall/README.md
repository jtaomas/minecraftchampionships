# Hole in the Wall (`hitw`)

Plugin `McmHoleInTheWall` for MinecraftMondayCore. Start it with `/mcm play hitw`.
Built to play like **MCC event Hole in the Wall** (audit and plan: `PLAN_MCC_HITW.md`; wall list: `WALLS.md`).

## Rules
- **3 rounds, no time limit** (owner 2026-12-01; MCC is 3:00). Everyone spawns on MCC's Classic platform in the void world `mcc_hitw`: a 12x12 octagonal ring
  (grey tiles, black rims) with a hole in the middle. Teams stand together around the ring; no pads.
- Slime walls with piston caps (5 high, 14 wide = the deck plus one block each side) slide in from the North, East,
  South and West. Their holes are MCC's own diagrams (Classic set by default), one difficulty set at a time:
  Easy, then Medium from 0:30, Difficult from 1:00, Extreme from 2:00. Some holes you walk through, some are raised
  slots you jump into (some with ladders).
- If a wall reaches you and you are not inside a hole, it pushes you off. Falling below the platform knocks you out
  and you spectate (kept around the arena). Late joiners spectate the running round and play from the next one.
- Living players glow and pass through each other. Nobody can hit anybody.
- **Ramp** (MCC difficulty names on the sidebar and top bar; owner 2026-12-01: no Very Easy, the round opens with the
  last 10 s of Easy and climbs more slowly to the same Extreme): Easy 0:00, Normal 0:10, Moderate 0:32, Challenging
  0:54, Difficult 1:16, Very Difficult 1:38, Extreme 2:00, Crazy Extreme 2:30. Walls get faster at 0:54, 1:38, 2:00 and
  2:30; launches come closer together and, from Normal, two (later three) walls can come at once from different sides.
  Chat says `⚠ Wall difficulty increased!` / `⚠ Wall speed increased!` like MCC.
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
- `schedule.steps` (difficulty ladder), `schedule.new-wall-type-seconds`, `schedule.shrink-seconds`,
  `schedule.shrink-warning-seconds`.
- `visuals.sideswipe-hint` (the "SIDESWIPE -> your LEFT" title): on (owner 2026-12-01; MCC has none).
- `visuals.type-caps` (coloured caps per type), `visuals.announce-incoming` (action bar per wall): off, MCC shows neither.
- `players.glow` (on), `players.ghosts` (the old see-through look, off).
- `debug-walls: true` logs every wall's pattern and types.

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
