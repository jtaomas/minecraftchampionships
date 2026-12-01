# gridrunners15 vs real MCC Grid Runners vs the 15th Anniversary party version

Sources: real MCC = `SPEC_MCC.md` (wiki, gr-1/gr-2 notes); 15th = comments in `Mcc15Game.java` (pack lang strings, "You have 1 minute in each room"; the Reborn repo reconstruction); ours = `Mcc15*.java` + `mcc15:` in `config.yml`.
Caveat: the 15th Anniversary game logic ran on Noxcrew's server and is not in the Bedrock download (no functions/scripts). The only hard facts about it are the lang strings and the room titles. The Reborn repo could not be read here (`gh` is not authenticated; an earlier note, `research/mcc_archive/source_hunt/src-2/notes.md`, says its tree was empty and may only publish releases). So "15th" values marked "inferred" come from our own agent's reading, not a verified source.

## Status (2026-12-01): PLAN_MCC_FIXES.md is implemented
`gridrunners15` now follows real MCC Grid Runners on every point below that the plan covered. What is still different is flagged.

| Point | Real MCC | Ours now (`gridrunners15`) |
|---|---|---|
| Length | 12:00 limit | `mcc15.game-seconds: 720`; ends early when every team finished; teams not finished are DNF |
| Rooms | 8 challenge + sprint | Defeat the Beasts, Copy the Painting, Bake some Cakes (the converted map) + 5 ORIGINAL annex rooms built by code (Target Booths, Hold the Bridge, Beacon Climb, Code Wall, Secret Digits) + the sprint. Not copies of MCC rooms. Each annex room can be disabled in config; annex off = 3 rooms + sprint |
| Advance | Per team, when the room is cleared | Per lane stage machine: clear condition per room (waves, paintings, cakes, 12 targets, all on the exit pad, 6 lamps, code rounds, 4 digits), `clearStage()` opens that team's door only. No global timer, no straggler sweep |
| Teleports | none (rooms are connected) | Walking doors between rooms 1-3 and between annex rooms. Two teleports: Cake -> first annex room and last annex room -> sprint (3 s title first, `mcc15.transit-seconds`). The map has no free space beside the Cake exit for a physical link |
| Scoring | Team pools, paid at the end | Room placement 175 -17/place (rank = least time in the room, `coins.room-rank`), course placement 500..55 for finishers; team pools split with `ctx.teamShare`, paid at the end (`coins.pay-timing: end`). No personal coins (`mcc15.coins.personal: false`) |
| Finish | Course time | The team finishes when all its online players crossed the line (`mcc15.finish.require-all`); arrival order = course place |
| Damage | Immune | All damage cancelled; falling or leaving the lane puts you back at the room spawn |
| HUD | CURRENT ROOM / ROOM TIME / ROOMS COMPLETED, 12:00 bar | Same: shared top-5 "Rooms Completed" list, per-player footer, `TIME LEFT` bar, objective action bar, "Your team completed [Room] in 00:41 in [2nd] place" chat, ROOM COMPLETED banner |
| Reconnect | | A team member who rejoins goes back to his team's room spawn |

Still not verified against real MCC: pool/room-rank details come from the wiki notes, the "all members must cross" and the two teleports are our decisions (all behind config), and the five annex rooms are our own designs.
