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
| Scoring | Team pools, paid at the end | Room placement 175 -17/place (rank = least time in the room among teams that cleared it so far), course placement 500..55 for finishers; team pools split with `ctx.teamShare`. **Paid as you go** (owner 2026-12-01, `coins.pay-timing: immediate`): room pool at the clear, course pool at the finish line. `end` = MCC behaviour. No personal coins (`mcc15.coins.personal: false`) |
| Finish | Course time | The team finishes when all its online players crossed the line (`mcc15.finish.require-all`); arrival order = course place |
| Damage | Immune | All damage cancelled; falling or leaving the lane puts you back at the room spawn |
| HUD | CURRENT ROOM / ROOM TIME / ROOMS COMPLETED, 12:00 bar | Per-player sidebar (GrHud): `Room 3/8: Bake some Cakes`, `Room Time`, `Goal`, then a dotted `Rooms Completed` team list; `TIME LEFT` bar; action bar = your job in the room; "Your team completed [Room] in 00:41 in [2nd] place" chat, ROOM COMPLETED banner |
| Reconnect | | A team member who rejoins goes back to his team's room spawn |

Still not verified against real MCC: pool/room-rank details come from the wiki notes, the "all members must cross" and the two teleports are our decisions (all behind config), and the five annex rooms are our own designs.

## 2026-12-01 owner feedback pass

1. **Sidebar** (GrHud): sentence case, aqua labels, white values, yellow heading, dot-padded counts. Per player, under the coin block:
   ```
   Room 3/8: Bake some Cakes
   Room Time: 00:41
   Goal: 1/2 cakes
   
   Rooms Completed:
   1. Red Rabbits ........ 5/8
   2. Blue Bats .......... 4/8
   3. Lime Llamas ...... ✔ 1st
   4. Your team ......... 3/8   (your own team replaces row 4 if it is lower)
   ```
   Sprint: `Final Sprint: Race to the finish!` + `Course Time`; finished: `Course completed! 2nd` + `Course Time`.
2. **Coins as you go** (GrCoins): `coins.pay-timing: immediate` (jar + live config). At the clear, the room pool (175 -17 per provisional place) is split with `ctx.teamShare` and paid per online member with `ctx.addObjectiveCoins(uuid, share, "ROOM COMPLETED!", "Room 3 cleared, 2nd")`, so the core prints `+44 coins (Room 3 cleared, 2nd)`, plays the coin ding and shows the banner. Course pool at the finish line: `+125 coins (Course completed, 1st)`. Rooms/course not paid by then are paid at the end (`end` mode pays everything there). NOTE: the replica (`MrGame`) reads the same `coins.pay-timing` key.
3. **Sounds** (GrSounds, pack keys from `BlockShowdown_Pack.zip` with vanilla fallbacks): room completed `mcc.room_complete`; action steps `mcc.gr.glyph_solve` (target hit, lamp lit, correct colour/digit, plate pressed uses `mcc.ui.click`); bigger steps `mcc.gr.glyph_complete` (wave, painting, booth, code round); wrong input `mcc.sot.chest_wrong`; key/code accepted `mcc.sot.key_vault`; door `mcc.gate_open`; countdown `mcc.countdown` (once at 3) + `mcc.go`; room entry / player crossed `mcc.checkpoint`; course completed `mcc.finish`; transit `mcc.pad.teleport`; paint `mcc.gr.paintpot`/`mcc.gr.paintbrush`; cake `mcc.gr.food_correct`/`mcc.gr.cake_complete`. (The old code asked for `mcc15.gr.*` keys that do not exist in the pack: pack players heard nothing.)
4. **Team rooms**: every annex room scales with online players and gives each a job (action bar shows "your job"): Target Booths 1-1-1-1 (sealed booths, booths = players 2..4, "next booth" button), Hold the Bridge 2-2 (colour-coded plates, 2 per colour for 4 players), Beacon Climb (all lamps lit at once; lamps = players + 2; standing holds a lamp, it dies 20 s after you leave), Code Wall 2-2 (readers/pressers), Secret Digits 1-1-1-1 (3 digits under 4 players). Original rooms: Painting 1 painting for a solo, Cakes one less for 1-2 players.
5. **Defeat the Beasts**: waves of `mobs-base + mobs-per-player x players` (16 for 4), at most `max-alive` (12) alive per lane, mixed types (zombies/husks/spiders/skeletons; strays/bogged/cave spiders/slimes; final Ravager's Temple wave with vindicators, pillagers and a ravager), the last 3 of each wave hidden in random corners, everything left glows after 20 s. Bow + sword kit. Config `mcc15.rooms.beasts.*`.
6. **Annex v2** (`Mcc15Annex.VERSION = 2`, emerald block at (2159, 81, 4293) per lane): lanes with v1 are cleared and rebuilt automatically on enable / game start. Rooms got in-world boards (TextDisplay) saying what to do, numbered/colour labels, progress lamps and particles.

## Shared helpers for the replica (no Mcc15 dependency)
| File | What |
|---|---|
| `GrHud.java` | `roomLine(n, total, name)`, `timeLine(label, ticks)`, `teamList(rows, maxRows)` (dot-padded "Rooms Completed" list, own team kept visible), `Row` record, `mmss` |
| `GrCoins.java` | `roomPool`, `coursePool`, `payPool(ctx, members, pool, banner, reason)` (teamShare + addObjectiveCoins), `roomReason(n, place)` "Room 3 cleared, 2nd", `courseReason(place)` |
| `GrSounds.java` | enum of cues (`ROOM_COMPLETE`, `ACTION`, `STEP_DONE`, `WRONG`, `KEY_USED`, `DOOR_OPEN`, `COUNTDOWN`, `GO`, `COURSE_COMPLETE`, `CROSSED`, `ROOM_ENTER`, `TELEPORT`, `LAUNCH`, `PAINTPOT`, `PAINTBRUSH`, `INGREDIENT`, `CAKE_BAKED`, `CLICK`): `cue.play(player | players [, volume, pitch])`, pack sound or vanilla fallback |
