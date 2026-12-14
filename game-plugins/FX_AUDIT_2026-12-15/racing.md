# FX audit 2026-12-15 - racing (Race, TGTTOS, Ace Race)

Sources: `mcc_archive/coin_feedback/R2_VODS.md` and frames (`tgttos_finish/tg_t00043.750.png`, `ar_finish/ar_t00423.700.png`, `ar_checkpoint`),
`mcc_archive/endgame_chat/NOTES.md`, `sounds/event/` (README/notes), pack `resourcepack/pack/assets/minecraft/sounds.json`.
No new VOD clips downloaded (archive settled everything needed). `mcc_archive/ace_race/` is empty; Ace Race material is in `coin_feedback/`.

## TGTTOS / Race (whack a chicken)
| Moment | MCC (source) | Ours before | Verdict |
|---|---|---|---|
| Countdown / go | "Chaos begins in... 3 2 1" (tg-3 notes), no "GO!" | core `McmFx.countdown`, "Chaos begins in..." | keep (core owns it) |
| Round intro | map title card | `titleCard` + map line | keep |
| Own finish chat | `[+240 coin] [chicken] You whacked <x>, finishing in 1st Place!` (frame) | TGTTOS: coin reason "You whacked a chicken, finishing in 1st place!"; Race: "Finished in 1st place" | change: "Place" capitalised; Race now uses the same whack wording (finish-line variant: "You crossed the finish line, finishing in Nth Place!") |
| Others' finish chat | `[chicken] <team icon> Name whacked <x>, finishing in 2nd Place!` in cyan, no coin prefix (frame) | made-up green "check Name whacked a chicken! 2nd place (time, +pts)" sent to everybody, duplicating the personal line | change: cyan MCC line with team icon (pack glyph or coloured square), sent to everyone except the finisher |
| Finish title | none; only coin burst, hit flash, ding (R2_VODS 1e) | big "1st / Whack! time" title | change: title removed, time on action bar; coin burst, chicken hit, fireworks kept |
| Finish sound | the common award ding (core coin line) + whack | toast/levelup + chicken hurt + crit | keep (similar) |
| Round end | "Round Over!" title; `The winner of this round is <icon> <Name>!` cyan (endgame_chat) | "Round Over!" title + "[square] The winner of round N is Name!" | change wording/colour of the winner line; title kept |
| Round recap | top times list | core `recapTimes` top 5 per round | keep |
| Time skip / DNF | not in footage | made-up but functional | keep |
| Game end | core recap (team table, best players, top 5, standings) | made-up "final top-5 #1 name - pts" + `placementReveal` | change: made-up list removed (core recap covers it). `placementReveal` call left as is (core agent replaces its body). Kept the private "Your rounds: ... | points" line. No podium reveal in the plugins. |

## Ace Race
| Moment | MCC | Ours | Verdict |
|---|---|---|---|
| Countdown/go | core | core | keep |
| Checkpoint | chat `[boot] Lap 3/3 - Checkpoint 10/11 - (00:06.85)` + red/green delta, no coins | HUD checkpoint line + flash + `mcc.ui.score` | untouched (off limits) |
| Lap complete | green pixel-font title `Lap 3/3`, under it green/red `▲-00:00.05` delta, `LAP COMPLETED!` box, chat `You finished lap 3/3 in 02:18.05!` | gold "LAP 2/3 / Keep going" title (next lap number), chat line + box already MCC | change: green "Lap n/N" (the lap just finished) with ▲/▼ delta against the best earlier lap; box and chat kept |
| Finish | `Lap 3/3` title + delta, then white action bar "You finished in 1st place"; chat `[+N] [boot] You finished the race in 07:03.95 and made 1st Place!` | blank title + subtitle "You finished in 1st place"; chat already MCC | change: title as lap title, "You finished in Nth place" moved to the action bar |
| Lap times list | "Your lap times" recap (MCC 8 footage, earlier) | present | keep |
| Time out | n/a | "ACE RACE - Time" | small change: readable text |
| End recap | top-10 times + fastest laps via `recapTimes` | present | keep |

## Changes
- `Tgttos/.../TgttosGame.java` whack() (~l.1030-1050), new `announceFinishToOthers`, endRound winner line (~l.551), finalResults (~l.577).
- `Race/.../RaceGame.java` whack() (~l.1955-1975), `announceFinishToOthers`, endRound winner line (~l.644), finalResults (~l.670).
- `AceRace/.../world/WorldRace.java` lap block (~l.358-378), finish() (~l.405), `lapDelta`/`prevBestBeforeFinish`, end() broadcast.
- Built and copied to `plugins/` and `plugins/update/` (McmRace, McmTgttos, McmAceRace). Nothing tested in game.

## Core-helper requests
None. (Reminder: `McmFx.placementReveal` is still called by Race and TGTTOS finalResults; it needs the core replacement or it still shows the 3-2-1 reveal.)

## Missing pack sounds
`mcc.finish` (`sounds/event/checkpoint/finish.ogg`, 10 s team fanfare), `mcc.checkpoint`/`checkpoint_pass.ogg` as the real MCC file, `mcc.ui.challenge_complete`. The pack only maps `mcc.*` names to mcmshow stand-ins. TGTTOS finish uses the core coin ding, so no extra pack sound is needed.

## Could not verify
Exact MCC wording of the chicken name ("whacked <x>" is a fan's name in MCC; ours says "a chicken"); whether MCC shows a TGTTOS round-end personal "you achieved Nth Place" line; the exact delta reference in Ace Race (we use your best earlier lap); colour of the lap-box sound. Nothing run in game.
