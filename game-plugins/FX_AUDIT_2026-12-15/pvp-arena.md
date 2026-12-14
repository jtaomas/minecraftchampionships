# FX audit: Dodgebolt + Battle Box (agent pvp-arena)

## Evidence
Archive (db-1/2/3, bb-1..3, ANIMATIONS.md, endgame_chat) plus one new clip. Wiki pages carry no chat/sound wording.
The official pack's sound events are generic (321, go, death, victory, crowd); no Dodgebolt- or Battle Box-specific cues exist in the archive, and db-2/db-3 could not isolate any from broadcast audio. So sound choices are "closest MCC generic cue", not per-game ripped sounds.
Seen in MCC frames (Philza POV, MCC Project G.L.O.P.): kill chat `[skull] [icon] Victim was tagged by [icon] Shooter`; red `(!) The arena is about to shrink!`; pink `Round Over!` + `NEXT ROUND IN: 00:17`; victory banner = gold crown, team icon+name in team colour, `TAKE THE CROWN`; then lobby `EVENT OVER IN`. **No other round chat** (no "X wins round N" line) exists in MCC.

## Dodgebolt moment table
| Moment | MCC | Ours before | Verdict |
|---|---|---|---|
| Intro / rules | how-to-play pages, crowd | chat header only, silent | CHANGE: crowd cheer at start (DodgeboltGame start(), ~l.172) |
| Countdown | cyan "Starting in N", mcc.countdown tick, go cue, no GO title | same (l.483-492) | keep |
| Arrow spawn/pickup | violet arrow glyph over holder | glyph, vanilla pickup sounds | keep (no MCC sound known) |
| Shot | bow | vanilla shoot | keep |
| Kill | `was tagged by` chat, core kill ding | same chat, death sound | keep chat; CHANGE: crowd reaction (mcc.crowd.cheer 0.3 @1.15) to everyone in the arena world on each elimination in LIVE (~l.905) |
| Shrink warning/drop | red chat twice, ring blink | same | keep |
| Round end | pink "Round Over!", NEXT ROUND IN bar, round-end sting | title + crowd cheer + toast | CHANGE: winning side hears mcc.victory.big_success 0.7 (fallback toast) (~l.598) |
| Match point | none known in MCC | none | ADDED (non-MCC pizazz, small): red bold `MATCH POINT` appended to Round Over subtitle + delayed low crowd cheer |
| Champion | banner crown/name/TAKE THE CROWN, fireworks, win music | banner, win sting, cheer, fireworks | CHANGE: layered big_success 0.6 and three more crowd cheers every 3 s (~l.783) |
| Extra chat "X win round N", "is behind so both arrows drop" | not in MCC | present | left (informative, not removed since owner wants more life, flagged as invented) |

## Battle Box moment table
| Moment | MCC | Ours before | Verdict |
|---|---|---|---|
| Intro chat/title card | logo card, rules pages | chat + titleCard | keep |
| Kit room countdown | `Starting in N`, mcc.countdown | vanilla pling pitched | CHANGE: mcc.countdown with pling fallback (BattleBoxGame ~l.738) |
| Gates open | go cue, no FIGHT title | "FIGHT!" title + dragon growl | CHANGE: title cleared, mcc.go with dragon-growl fallback (~l.919); gate glass/piston/bell/horn kept |
| Kills | tagged chat + core ding | core | keep |
| Round won | sting | toast | CHANGE: mcc.victory.big_success 0.7 with toast fallback (~l.1150); lost/draw sounds kept |
| Round recap / game end chat | recap blocks | owner-tuned (2026-12-12) | keep |
No coin logic touched.

## Builds
McmDodgebolt.jar and McmBattleBox.jar built and copied to plugins/ and plugins/update/.

## Core-helper requests
None required. (McmFx.packSound swallows "mcc.kill" and plays nothing for "mcc.teammate_down", which the pack lacks; harmless.)

## Missing pack sounds
MCC `games.global.music.roundendmusic`, `gameendmusic`, `timer.round_end`, `objective.team_eliminated`, `early_elimination` (names from mcc_java_pack_1_18 assets/mcc/sounds.json; audio files only in the MCCI pack under archive resource_pack/event/downloads/mcc_java_pack_1_18). Adding `roundendmusic` and `team_eliminated` to the pack would be the best upgrades for Dodgebolt/Battle Box.

## Could not verify
Nothing tested in-game. No audio listened to (can't); sound mapping is from event names. Round-over chat in MCC beyond kills/shrink was not seen in the clip.

## VOD clip
https://www.youtube.com/watch?v=3yYX59MrD_c (Philza, MCC Project G.L.O.P.) 03:28:30-03:31:30 (3 min); video deleted; frames in mcc_archive/dodgebolt/fx_2026-12-15/frames/ (sheet_a.jpg, banner_t66.jpg, chat_t*.jpg). REFERENCE_IMAGES.md entry not written separately; this report is the log.
