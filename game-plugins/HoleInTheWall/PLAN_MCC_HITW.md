# Hole in the Wall: make it play like MCC event HITW (plan, 2026-12-01)

Goal (owner): identical to MCC **event** Hole in the Wall, 3 rounds x 3:00. Owner history kept: Waltz and Sike
exist and work like MCC but ship **switched off** (`wall-types.waltz/sike: false`); Sideswipe stays on.

## Sources

| Tag | Source |
|---|---|
| WIKI | mcchampionship.wiki.gg/wiki/Hole_in_the_Wall (read 2026-12-01): 3 rounds x 3 min, 11 wall types + exact descriptions, types at 0:30 / 1:40 / 2:20, Standard + Sike from the start, coins, history |
| OFF | `research/mcc_official_scoring_2026-12-01.md`: 2 per fall, 2 per wall, 100/70/30 split, "round ends at once if only one team is left" |
| FS | `hitw-2/frames/fs_021835_magiccouncil_wall-type-appearing-banner.jpg` (MCC Fall Stars, 02:28 left) |
| AZ | `hitw-1/frames/0111xx-0116xx_frozenpit_*` (MCC Absolute Zero, rounds 1-2) |
| CTW | `hitw-1/frames/0202xx-0205xx_dehef_*` (MCC Colour the World, older HUD) |
| GIF | platform GIFs `hitw-1/frames/classic_platform_shape_mccR.gif`, `hitw-2/frames/evt_HITWPlatform-Classic4.gif` (identical), read cell by cell |
| CF | `research/mcc_archive/coin_feedback/R2_VODS.md` (HITW chat lines, no per-wall pop-up) |
| NOTES | `hitw-1/notes.md`, `hitw-2/notes.md` |

## 1. Audit: ours (before) vs MCC

### Rounds and flow

| Item | Ours before | MCC event | Source |
|---|---|---|---|
| Rounds | 3 | 3 | WIKI |
| Round length | 4:30 main + 1:00 OVERDRIVE = 5:30 | **3:00**, no overdrive | WIKI, AZ timer `00:50` at 2:10 |
| Overdrive | yes (3-4 walls, 40 blocks/s) | does not exist | WIKI, all frames |
| Start countdown | 5 s | `GAME STARTING IN: 00:10` + `Starting in 10` | AZ 011101 |
| Between rounds | 4 s, then 5 s countdown | `Round Over!` then `NEXT ROUND IN: 00:29`, last ~8-10 s `Starting in` on the reset platform (~30 s) | AZ 011316, 01:13:37 |
| Round ends early | 1 player left | **only one team left** (or one player) | OFF, AZ (`1/40` at round over) |
| Time-out | survivors tie 1st | survivors share the placement | WIKI |
| Platform at next round | rebuilt | fully restored | NOTES |

### Ramp (difficulty)

| Item | Ours before | MCC event | Source |
|---|---|---|---|
| Difficulty names | MCCI ladder, but with a 70 s head start (starts at Normal) | starts **Very Easy**; `Normal` at 0:31/0:32, `Very Difficult` at 1:40-1:41, `Extreme` at 2:10 (2:05) | AZ 011101, FS, AZ 011416, 011252, 011525, 011555 |
| Steps between those | linear levels every 35 s on a curve | **unknown**; names in between (Easy, Moderate, Challenging, Difficult, Crazy Extreme) from the MCCI ladder; times interpolated (marked estimate) | NOTES (MCCI table) |
| "Wall difficulty increased!" | per tier band | at **0:30** (with shrink 1 + new type) and at **~1:00** (with speed + shrink 2) | FS, AZ 011416, CTW 020415 |
| "Wall speed increased!" | every level | at **~1:00**, **1:40**, **~2:05** (alone at 1:40 and 2:05) | CTW 020415, AZ 011252, AZ 011316 |
| Wall speed values | 6..2 ticks/cell | **unknown** (MCCI HUD shows only %); kept our scale 6 -> 5 -> 4 -> 3 -> 2 ticks/cell at the MCC moments (estimate) | - |
| Wall hole sets | E/M/D/X mixed by weights per level | 2025 HUD `WALLS: EASY` -> `MEDIUM` (by 1:02) -> `DIFFICULT`: the four diagram sets are used **in order**, one set at a time | CTW 020315, 020415 |
| Walls per round | gap from travel time | survivor dodged **24 walls in 2:05** (~one every 5 s) | AZ 011316 chat |

### Walls at once

| Item | Ours before | MCC event | Source |
|---|---|---|---|
| One at a time until | 1:30 real (owner) with "DOUBLE WALLS" title + 30/10/5 s warnings | no warning/title exists; two walls on the platform at once already at **Normal (0:32)** | FS frame (two walls crossing) |
| Doubles/triples later | chance tables | more overlap as it ramps; exact rule **unknown** -> chance per difficulty step (estimate) | FS, CTW 020340 (walls from three sides) |

### Wall types

| Type | MCC event (WIKI text) | Ours before | Plan |
|---|---|---|---|
| Standard | "Regular wall." | yes | same |
| Sike | "Fake wall that tries to confuse you." Stops at the edge, then vanishes or waits for the platform to clear and keeps going (since MCC 4KO) | vanished right before the platform; owner turned it **off** | both branches (stop, then vanish or wait-and-continue); **off by default** |
| Ender | "The wall can teleport to the other side of the platform." | teleports at the edge | same |
| Frozen | "The wall occasionally freezes up instead of moving." | 1-2 stops | 1-3 stops anywhere on its track |
| Morph | "The wall changes shapes before reaching the platform." | yes | same |
| Returning | "Turns around instead of disappearing." | **off** (playtest aFein) | **on** (MCC type) |
| Sprint | "The wall alternates between strolling and sprinting." | yes | same |
| Sideswipe | "The wall rotates around to catch players off guard." | quarter-turn jump + owner's "in FRONT of you" title | kept (owner); hint title is a switch, **off** (MCC has none) |
| Trick | "The wall suddenly rushes the platform before breaking." | yes | same |
| Waltz | "The wall moves by two blocks at a time." | MCCI 3/4 rhythm; owner turned it **off** | 2 blocks per step at the same average speed; **off by default** |
| Warp | "The wall warps forward to get to the platform faster." | yes | same |
| Rush, Sandwich, Dance, Vengeful | MCC **Island** only, not event | on | kept, **off by default** |
| Types at start | Standard + Sike (wiki); hitw-2 notes say "+ one other" (that line is MCCI) | none at start, 7 unlocks 1:40-5:40 on the difficulty clock | Standard (+ Sike if on) at start, **one new type at 0:30, 1:40, 2:20**, random per round |
| Stacking | 10% Frozen/Sprint/Morph | "a wall can be both Frozen and Waltz" | movement types (Frozen, Sprint, Waltz, Morph) can stack; chance unknown (15%, estimate) |
| Signal | coloured piston caps + action-bar "⚠ <type> from the North" for every wall | walls all look the same (slime + piston caps); only the new type is announced | caps/announcements become switches, **off** |
| New type cue | subtitle + chat `New Wall Type appearing:` | big aqua title `Wall Type appearing:` + white subtitle `<Type>`; chat `New Wall Type!` + `↳ <Type>: <description>` | copied |

### Platform

| Item | Ours before | MCC event (Classic, MCC R+/18+) | Source |
|---|---|---|---|
| Shape | 17x17 solid square | **12x12 octagonal ring** (cut corners) with a 4-wide centre hole | GIF (720 px = 12 x 60 px cells) |
| Shrink | 2 rings from the **outside** at 2:05 / 3:10 | 2 steps from the **inside out** ("circular floors shrink inside out", MCC 14): hole grows to 6 then 8 wide | GIF, WIKI history |
| Shrink times | 125 / 190 s | **0:30** and **~1:00** ("Platform shrinking!") | FS, AZ 011416, CTW 020415 |
| Warning | ring turns red 5 s before | the blocks turn red at the "Platform shrinking!" line, removed shortly after (delay unknown, 3 s estimate) | CTW 020415, FS (red tiles at 0:32) |
| Colours | white/light grey checker, black + grey rims | grey tiles, black rims | GIF |
| Team pads | coloured cross pads | none; everyone just stands on the deck | all frames |
| Wall width | 17 lanes = platform width | 14 lanes (the diagram width) = platform + 1 each side ("walls one block longer on each side", MCC 3) | WIKI history, diagrams |

### Hole patterns

| Item | Ours before | MCC | Plan |
|---|---|---|---|
| Set | 70 MCCI diagrams (Classic, Fishbowl, Highrise) mixed | per map: Classic map uses the Classic set (E5, M3, D7, X7) | Classic set by default (`wall-sets`), others selectable |
| Placement | 14-wide pattern stretched to 17 lanes with a random 1-2 lane shift | 1:1 on the 14-wide wall | 1:1 (random mirror kept: same as seeing it from the other side) |
| Tier | weighted mix per level | one set at a time, stepping up | Easy -> Medium (0:30) -> Difficult (1:00) -> Extreme (2:00, estimate) |

### Players, HUD, scoring

| Item | Ours before | MCC | Source / plan |
|---|---|---|---|
| Player look | invisible "ghosts" to each other | visible players with glowing outlines, no collision (players overlap) | FS/AZ frames; glow on, ghosts off (switch); collision already off server-wide (TAB) |
| PvP / knockback | none (owner) | **unknown**, no punching seen | unchanged |
| Spectating | spectator above the arena | same | unchanged |
| Sidebar | Round, Difficulty, Players | `ROUNDS (1/3)`, `PLAYERS REMAINING: x/40`, `DIFFICULTY: NAME` (that order) | reordered; per-player round placements `[2nd] [8th]` need a per-player sidebar line the core cannot draw above the coins -> not copied |
| Top bar | TIME LEFT / OVERDRIVE | TIME LEFT 3:00, NEXT ROUND IN, GAME STARTING IN | copied |
| Chat cues | own strings | `⚠ Wall difficulty increased!`, `⚠ Wall speed increased!`, `⚠ Platform shrinking!`, `Only N players remain!`, `<Team> was eliminated.`, `<Name>, you achieved Nth Place!`, `The winner of this round is <Name>!`, joke death lines | AZ, CTW, CF |
| Per-wall pop-up | none | none | CF |
| Fall coins | 2 to everyone standing | 2 | OFF |
| Wall coins | 2 to everyone alive per wave, immediately | 2 per wall, paid as one line `You received X from dodging N walls this round.` when you fall or the round ends | OFF, AZ chat |
| Placement | 100/70/30 split | same | OFF |

## 2. Change plan

1. **Round = 3:00** (`round-seconds: 180`), no overdrive, 10 s start countdown, ~30 s break (20 s `NEXT ROUND IN` + 10 s `Starting in`).
2. **Difficulty steps table** (`schedule.steps`, round seconds): Very Easy 0:00, Easy 0:15, Normal 0:30, Moderate 0:45,
   Challenging 1:00, Difficult 1:20, Very Difficult 1:40, Extreme 2:00, Crazy Extreme 2:30. Each step: wall set, speed,
   launch gap, double/triple chance. MCC-confirmed points: Very Easy start, Normal 0:30, Very Difficult 1:40, Extreme
   by 2:05, difficulty+ at 0:30 and 1:00, speed+ at 1:00, 1:40, 2:00. The rest is estimated and marked in the config.
3. **Chat/banner cues** only when MCC shows them: difficulty+ when the set steps up, speed+ when walls get faster,
   Platform shrinking!, Wall Type appearing title + "New Wall Type!" chat with the wiki description. No "DOUBLE WALLS"
   title, no per-wall action bar, no overdrive.
4. **Wall types**: 11 event types, each switchable (`wall-types.*`), Waltz and Sike **false**, MCCI four false.
   Standard (+Sike) at start, one new type at 0:30 / 1:40 / 2:20, random per round. The new type's first wall is that
   type. Sike: stop at edge, then vanish or wait for the platform to clear and continue. Waltz: 2 blocks per step.
5. **Platform**: Classic MCC 12x12 ring from the GIF; inside-out shrink at 0:30 and 1:00 (red at the call, gone 3 s
   later). No team pads; teams spawn grouped around the ring.
6. **Walls**: 14 lanes (platform + 1 each side), MCC patterns laid 1:1, Classic set by default.
7. **Players**: visible + glowing (switch `players.glow`), ghosts off (switch `players.ghosts`).
8. **Scoring**: per-wall count, paid on fall / round end in one line; round ends when one team is left; MCC chat lines.
9. Config template and live config rewritten (`# [MCC]` on changed keys, coins kept). README/WALLS.md updated.

Not identical (and why) — see section 3 of the final report; summary:
- exact speeds, launch gaps and double-wall rules are not published or measurable from the clips (estimates);
- Sideswipe jumps a quarter turn instead of a visible rotation (blocks, no display entities);
- only the Classic map (no themed arenas, no per-player round placement row in the sidebar);
- walls are 5 blocks high (the diagram height), the arena around the platform is our simple void build.
