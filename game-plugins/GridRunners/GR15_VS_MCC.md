# gridrunners15 vs real MCC Grid Runners vs the 15th Anniversary party version

Sources: real MCC = `SPEC_MCC.md` (wiki, gr-1/gr-2 notes); 15th = comments in `Mcc15Game.java` (pack lang strings, "You have 1 minute in each room"; the Reborn repo reconstruction); ours = `Mcc15*.java` + `mcc15:` in `config.yml`.
Caveat: the 15th Anniversary game logic ran on Noxcrew's server and is not in the Bedrock download (no functions/scripts). The only hard facts about it are the lang strings and the room titles. The Reborn repo could not be read here (`gh` is not authenticated; an earlier note, `research/mcc_archive/source_hunt/src-2/notes.md`, says its tree was empty and may only publish releases). So "15th" values marked "inferred" come from our own agent's reading, not a verified source.

## Answer to the owner's question
Real MCC Grid Runners is a 12:00 game (the wiki gives a 12 minute limit; MCC HT was shortened), so "about 10 minutes or more" is right for MCC. Our `gridrunners15` is not MCC Grid Runners. It copies the short party minigame, where the pack says "You have 1 minute in each room". Our game is 3 timed rooms of 60 s plus a 60 s sprint, about 4 minutes plus intro/straggler time. "4 rooms of 60 s" is accurate for what we built (3 challenge rooms + 1 sprint, all 60 s). It matches the party text, not real MCC length. Whether the party version really had only 3 challenge rooms is not verified.

## Comparison

| Point | Real MCC | 15th Anniversary party | Ours (gridrunners15) |
|---|---|---|---|
| Total length | 12:00 limit (about 8 to 12 min played) | Short party game; exact total unknown | about 10 s intro + 3x60 s + sprint up to 60 s = about 4.2 min max |
| Rooms | 8 challenge + 1 sprint (9) | Lang strings: Defeat the Beasts, Copy the Painting, Bake some Cakes (+ finish run); count inferred as 3+sprint | 3 challenge + sprint (`ROOM_BEASTS/PAINT/CAKE/SPRINT`, `Mcc15Course.java:24`) |
| Room types | Pool of 91 challenge rooms: kill, shoot, lamp/parkour, key/climb, build/craft, team-physics; fixed order per event; 5 sprint rooms | Kill beasts waves, copy a painting with brushes, bake cakes (eggs, milk, sugar, wheat) | Same three party rooms, then a sprint |
| Per-room timer | None per room; each room runs until cleared. Only the 12:00 game clock. Room time is measured for placement | 1 minute per room (lang string) | `mcc15.room-seconds: 60`, sprint `mcc15.sprint-seconds: 60` |
| How rooms advance | Per team: a room is cleared (objective met), "ROOM COMPLETED", door to the next room opens for that team only, so teams run at different speeds | Timer-driven (inferred from "1 minute in each room") | All lanes on one clock: `nextRoom()` fires when `roomTick >= len` for everyone. Doors open for all lanes at once; stragglers swept in after 15 s (`straggler-seconds`). Nothing a team does ends a room early |
| Scoring | Team coins: room placement by room time 175, -17 per place; course placement 500,400,320,255,200,155,120,95,75,55; split among members, paid on the score breakdown at the end | Personal activity coins (inferred) | Personal coins: kill 3, wave 10 (all in room), paint block 3, painting 10 (team), ingredient 5, cake 10 (team); paid at game end via `ctx.addCoins`. The `coins:` placement block at the top of config is for the classic `GridRunnersGame`, not used here |
| Finish bonus | Course placement coins (500 down to 55) | Unknown | `mcc15.coins.finish-bonus: []` (none) |
| Team layout | 10 teams of 4, each on an identical parallel lane; rooms designed for 4 (2-2, 1-1-1-1 splits) | Per-team copy of the course | One lane per team, `MAX_LANES = 12`; extra teams share the least-filled lane; solo players get their own lane. No split rooms |
| End condition | 12:00 timer ends or all teams finish; non-finishers DNF; bar graph of course times | Run ends after the sprint | Sprint timer (60 s) expires, or all participants finished (`allFinished()`), or everyone left. Winner = most personal coins, not fastest course time |
| Damage | Players damage-immune (except Mob Golf, Temple of BOOM) | Beasts room has mobs | Beasts room has real mobs and health; full health restored on each room change |
| HUD | Sidebar CURRENT ROOM / ROOM TIME / ROOMS COMPLETED x/8, 12:00 bar, room pips | Unknown | Sidebar `ROOM n/4`, "ROOM ENDS IN" / "SPRINT ENDS IN" timer, per-room action bar with coins |

## Does ours match the anniversary version?
Mostly yes on what is known: the three room titles, 1 minute per room, personal coin drops for kills/paint/cakes, and the converted Noxcrew map. Not verifiable: the exact total length, whether there was a timed 4th "room", the coin values (kill 3, wave 10, etc. are our tuning, not read from the original), and the sprint cap (`sprint-seconds` is flagged in config as "not in the original; the game must end").

## What to change to play like real MCC Grid Runners
The rooms themselves are party rooms, so true MCC play needs new rooms. Settings first, code second.

1. Game length about 12 min. Config alone cannot do it, since there are only 3 challenge rooms. Raising `mcc15.room-seconds` (e.g. 150-180) and `mcc15.sprint-seconds` (e.g. 120-180) in `config.yml` stretches it to about 8-10 min, but rooms would drag because they only end on the timer.
2. Per-team advance when cleared (the biggest difference). `Mcc15Game.java`: `tick()` (about line 491-501) uses one global `room`/`roomTick`; `nextRoom()` (about line 635) opens every lane's door. Needs a per-lane `room` and `roomTick` in `Mcc15Lane.java`, a per-room clear condition (all beasts waves done, painting finished, cake baked, then `setDoor(lane, room, true)` for that lane), and the 60 s value kept only as an optional cap.
3. Remove the global straggler sweep (`straggler-seconds`, `sweepStragglers()`), because real MCC keeps the team together by objectives, not by teleport.
4. Team scoring. Replace personal coins (`mcc15.coins.*`, `award()`, `endGame()` payout loop at lines 924-940) with the real pools: add per-lane room completion time, then room placement 175 -17/place and course placement `[500,400,320,255,200,155,120,95,75,55]`, split by 4. These values already exist as `coins.room-first`, `coins.room-step` and `coins.course-placement` at the top of `config.yml` (used by the classic game; reuse them). `mcc15.coins.finish-bonus` could carry the course placement list as a quick approximation.
5. End condition. Replace "sprint timer expires / most coins wins" (`tick()` and `endGame()`) with a 12:00 game timer (new `mcc15.game-seconds: 720`), all-teams-finished, DNF handling, and rank by course time (record the finish tick per lane in `finish()`).
6. Rooms. To reach 8 + sprint, add more rooms to `Mcc15Course.java` (`ROOM_*`, `ROOM_TITLE`, `ROOM_SPAWN`, `DOOR_X`) or reuse the classic plugin's rooms (`GridRunnersGame`, `rooms/`). The map only has 3 challenge rooms plus the sprint.
7. Damage. Make players damage-immune outside the Beasts room (`Mcc15Listener.java`).
8. HUD. Per-room "CURRENT ROOM / ROOM TIME / ROOMS COMPLETED x/8" (`updateSidebar()`, around line 893) and per-team "completed [Room] in [2nd] place" chat.
9. Team layout. Already per-team lanes, close to MCC. The 2-2 / 1-1-1-1 compartment rooms do not exist; that is new room work.
