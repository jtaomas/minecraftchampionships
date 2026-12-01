# Meltdown (McmMeltdown)

Start it with `/mcm play meltdown`. The plugin name is `McmMeltdown`, it needs `MinecraftMondayCore`, and it builds its arena in the world `mcc_meltdown` (a void world created on first start).

## How it plays
- The facility is a 7x7 grid of rooms with a glass roof. The walls are packed ice, snow and blue ice, and the floors are quartz and concrete. Doorways connect the rooms as a random maze plus extra openings, so every room can be reached on foot. The internal walls can also be mined. The quartz pillars, the outer wall, the floor and the roof cannot.
- Each side starts on its own coloured pad in a room on the outer ring. There is a 10-second countdown and players can't move during it.
- The facility freezes from the outside in. A room first gets a **warning**: a title, a siren, a frosted ceiling and snow creeping in. After 20 s it **freezes**: the ceiling turns blue, the floor slowly turns to ice and powder snow, and its coin crates are sealed in ice. Anyone in a frozen room gets Slowness and the frost overlay, and loses ½ heart/s, then 1 heart/s after 15 s, then 2 hearts/s after 35 s. Health does not regenerate naturally.
  - Outer ring: rooms freeze one by one between 80 s and 170 s.
  - Middle ring: between 190 s and 270 s.
  - Inner ring: between 290 s and 360 s.
  - The warm core freezes at 395 s.
  - Once a room has been frozen for 60 s it reaches "absolute zero" and heaters and warmers stop working there. The game lasts 8:00 at most.
- Kit:
  - **Ice Pick** (Efficiency III): mines walls and coin crates.
  - **Frost Bow** (Infinity, 1 s cooldown): one hit freezes an enemy in place. A frozen player shatters (is eliminated) after 40 s unless thawed. If every living member of a side is frozen, the whole side is eliminated.
  - **Heater** (a campfire you place): warms a 4.5-block radius for 25 s, for your own side only.
    - It protects teammates from the cold and heals ½ heart every 2 s.
    - It thaws frozen teammates. Thawing takes 5 s with one heater, and more heaters thaw faster.
    - One punch from an enemy breaks it, and you can punch your own to pick it up.
    - After a heater ends or breaks, there is a 10 s cooldown before you get the item back.
  - **2 Hand Warmers** (coal): right-click to heal 2 hearts and get 8 s of cold immunity. Crates have a 35% chance to drop another one.
  - **Facility Map** (a compass pointing to the core): right-click to see a coloured grid of the room states in chat.
  - Team-coloured leather chestplate and leggings.
- The action bar shows your room, its state, your distance to the core and your heater status. The sidebar shows players alive, sides alive, which ring is freezing, rooms frozen, the time to the next freeze and the coin crates left.

## Scoring
| Event | Points |
|---|---|
| Break a coin crate (about 130 per game: 2 per outer room, 3 per other room, 12 in the core) | +2 to the breaker |
| Freeze an enemy | +3 to the shooter |
| An enemy you froze is eliminated without being thawed (shatter, team wipe or cold) | +5 to the shooter |
| Survival: another player is eliminated | +1 to every player still alive |
| Placement of a side (1st, 2nd, 3rd, ...) | 25 / 18 / 14 / 10 / 7 / 5 / 4 / 3 / 2 per member, through `addSidePoints` |

- Placement is decided when a side is wiped out.
- If several sides are still alive at the time limit, they are ranked by unfrozen survivors, then by total survivors, then by total health. Tied sides share a place.
- With several sides, the game ends as soon as one side is left. With one side (solo testing), it ends when that side dies or time runs out.

## Known limitations
- There is a single round, not MCC's three. There is no team-shared telepickaxe (everyone gets a pickaxe), and there are no locked rooms or capture points.
- Rooms do not seal their doors when they freeze. The escalating cold damage forces players out instead.
- Thawing does not take points back from the shooter. The freeze bonus is paid in two parts instead: +3 on the freeze and +5 only if the victim is eliminated.
- Players who disconnect are eliminated, with no survival points for the others. If they come back during the game, they become spectators (the core's default).
- The arena is rebuilt from scratch at every start, which takes about 1 second. Between games only heaters and entities are cleared.

# Meltdown (15th Anniversary) - `meltdown15`

Start it with `/mcm play meltdown15`. Same plugin (`McmMeltdown`, config section `mcc15`). It plays **team-based MCC Meltdown** on the converted MCC x Minecraft 15th Anniversary facility (template world `mcc15_meltdown`). The design and the research behind every number are in `PLAN_MCC_MELTDOWN.md` and `game-plugins/research/mcc_archive/meltdown/`.

## Maps: Laboratory and Facility
`meltdown15` has two maps (`maps()` = `laboratory`, `facility`):
- **Laboratory** (MCC's own Meltdown layout): 31 rooms in a 7x7 diamond (rows 1, 5, 7, 5, 7, 5, 1) over a lava sea. 10 team spawn rooms on the edge, each with its own entrance stub and glass door; the 4 capture labs on the inner corners; the locked plus (4 reactor arms) and the core in the middle; the rest is an inner ring (4) and an outer ring (8) of themed labs (chemistry, servers, tanks, storage, generator, bio). Doorways between neighbours are 5 wide and framed by orange girders; the plus and the core are shut by blackstone plates until the inner-ring / core-doors events. Melt order: tip spawns, corner spawns, outer ring, inner ring, capture labs, plus, core.
- **Facility**: the converted 15th Anniversary facility below (good for 4 teams or fewer).
- Which one plays: `mcc15.map: auto` picks the Laboratory with `mcc15.laboratory.min-teams` (5) or more teams, else the Facility. `laboratory` / `facility` forces one. `/mcm map meltdown15 laboratory` (or `facility`; also in the admin map picker) forces the next game only. If the Laboratory world is not built yet the game falls back to the Facility and says so in chat.
- The Laboratory is built **by code** (`Md15LabGen` + `Md15LabRooms`) into its own void world `mcc_meltdown_lab` (no template folder). It is built in the background after server start (about 243,000 blocks at `build-ms-per-tick` 15 ms per tick, a few seconds), then kept; the block journal restores it after every round and game. `lab-world.version` in the plugin folder holds the layout version; a new version (or a `lab-world.dirty` marker left by a crash mid-game) deletes and rebuilds the world.
- Laboratory waves and crates: `mcc15.laboratory.schedule.waves` and `mcc15.laboratory.crates.per-type` / `per-zone` (zone ids `L<row><col>`, `CORE`). Shared event times (inner ring, capture crates, core doors, core crates, full meltdown) stay in `mcc15.schedule`.
- Previews: `python tools/lab_previews.py all|map|L22 ...` renders top-down and iso sheets into `previews/lab/` (needs the repo's `tools/render_preview.py`); `tools/LabPreview.java` also audits doors, floors, spawns, crate spots and floating blocks. Build log: `LAB_BUILD.md`.

## World handling (Facility)
- Each game copies the template folder to `mcc15_meltdown_run` and plays there. The template folder is never written.
- Every block the game changes (cages, crates, glass barriers, doors, melting, lava, heaters, lamps) goes through a block journal. Between rounds the journal puts the facility back, 25,000 blocks per tick during the `NEXT ROUND IN` timer (forced after 8 s).
- PvP is on, fall damage and natural regeneration are off, and the hunger bar is locked. Only lava hurts.

## Layout
- **Zones:** the ring of labs R1..R7, the control room R0, the two atrium halves A_E (garden) and A_W (main atrium), and the central CORE (the purple display case). The labs stand over a lava sea. The atrium and the core get lava poured under them as they melt.
- **Team entrances:** T1..T10, used in the order T1, T5, T7, T3, T6, T2, T4, T8, T9, T10. Each team waits in a stained-glass cage in its team colour (white for solo players). The side order is shuffled once per game, and teams move to a different entrance every round.
- **Doors:** D0..D6 join the labs and open at release. D7 and the cut doorways N1..N7 lead into the atrium and open at the inner-ring event.
- **Capture points:** CP_N, CP_S, CP_W and CP_E in the atrium, each a 3x3x2 stack of 18 crates behind lime glass. The **core** stack (18 crates) sits in the display case behind light-blue glass.

## Round (3 rounds, times after release; all in `mcc15.schedule`)
| Time | Event |
|---|---|
| Pre-round (30 s in round 1, 15 s after) | Teams are locked in their cages. Round 1 shows the 5 MCC tutorial texts, then a `Starting in` countdown. |
| 0 | Cages vanish and D0..D6 open. |
| 30 / 80 s | Warning for wave 1 (R1, R5, R7, R0) and wave 2 (R2, R3, R4, R6). |
| 90 s | `Doors to the inner ring are now open!` |
| 100 s | `Capture crates are now accessible!` (lime glass removed) |
| 150 s | `Doors to the central core are now open!` (display case removed) |
| 165 / 205 s | Warning for A_E, then for A_W. |
| 200 s | `Capture crates are now accessible!` (core shell removed) |
| 250 s | `FULL MELTDOWN IMMINENT! Protective doors are lowering.` Every open door lowers. |
| 300 s | `OVERTIME!` The core melts. |
| 330 s | The core is gone, everyone left falls into the lava, and the round ends. |

- Each zone goes **warning** (yellow, alarm, title), then **orange** 20 s later, then **melting** 20 s after that (red, lamps on, `ROOM MELTDOWN ALERT! Melting has begun.`), then **gone** 30 s later. While it melts, 6x6 columns turn to black concrete and drop away; the columns by a doorway go last.
- A door lowers as a dark shutter, top row first, during the last 10 s of a melt of either room it joins. Anyone standing in the doorway is pushed out to the side that is not melting.
- The round ends when one team is left. If the core crates are open and not all mined, the last team can keep mining until they are gone, the core melts or the team dies. With one side (solo testing), the round runs until that side is out or the core is gone.

## Kit and rules
- **Frost Bow** (slot 1): one arrow hit freezes an enemy. Arrows do no damage and teammates can't be frozen.
- **Heater** (slot 2): place it on the floor. It thaws teammates within 4 blocks: 5 s with one heater, faster with more. It lasts 20 s and comes back 10 s after it ends. One enemy punch breaks it; punch your own to pick it up.
- **Telepickaxe** (slot 3): there is one per team. Right-click the stone pickaxe to claim the team's pickaxe or take it from a teammate (3 s cooldown, none if the holder is frozen). Only the holder mines coin crates, and they break in one hit.
- **Facility Map** (slot 4): shows every zone in its meltdown colour, with locked zones hatched. It also shows the capture points that still have crates, this round's entrances, your cursor and your teammates.
- **Frozen:** you are encased in ice, glow, and see the snow vignette and a `FROZEN` title. You can't move sideways, shoot or use items, and your hotbar turns to blue ice. A `Heat:` bar fills while a teammate's heater is near. You still fall if the floor melts (`'s ice block crushed them in a fall`).
- **Team out:** when every living member of a team is frozen, the team is eliminated (`[☠☠☠] <Team> have all been eliminated!`, `TEAM FROZEN`). Eliminated players spectate from above the atrium.
- **HUD:**
  - The sidebar shows the round, teams alive, players alive and the next event.
  - The footer shows `Team: ●●●●` (white = alive, aqua = frozen, hollow = out).
  - The action bar shows your room and its meltdown state.
  - Chat announces `30/20/10 players remain!` and `Only N players remain!`.
  - Each round ends with a survivors line and the team placements, and the game ends with a summary line per player.

## Coins (MCC base values, x event multiplier)
| Action | Coins |
|---|---|
| Coin crate mined | 10 team pool |
| Freeze an enemy | +25 to the shooter, taken back if that player is thawed |
| Team placement **per round** (order teams were wiped out; teams still alive tie for 1st) | 210, 190, 170, 150, 125, 100, 80, 60, 45, 30 team pool |

## Testing
- Use `/mcm skipwait` to skip the countdown, jump to the next schedule event, or skip the break.
- Use `/mcm skip` to end the round now, paying the teams still alive tied for 1st.
- A player who rejoins watches the rest of the round and plays again from the next round.
- `mcc15.mobs.enabled: true` brings back the old PvE monsters from the escape version. They are not part of MCC Meltdown.

## Known limitations
- The heater lifetime, cooldown and thaw speed are not published by MCC, so they are config values.
- The frozen outline is visible to everyone, not only teammates (Bukkit glow).
- Our map has no orange girders, but the tutorial line about them is kept as MCC's text.
- The capture crates open 10 s after the inner ring. In MCC they open before it, but here the capture points are in the atrium.
