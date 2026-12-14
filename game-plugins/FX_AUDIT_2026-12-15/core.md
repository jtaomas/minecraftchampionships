# core FX audit 2026-12-15

## Moment: end of game / race (McmFx.placementReveal)
| | MCC | Ours before | Verdict |
|---|---|---|---|
| Title | red "Game Over!" big title; no 3rd/2nd/1st titles (endgame_chat/NOTES.md, TCC frames) | "3RD PLACE" -> "2ND PLACE" -> "1ST PLACE" titles 2.5 s apart, bells/orb sounds, "#N Team" chat lines (McmFx.java ~720-789) | change |
| Chat | recap block only (handled by recap.print) | extra "#1 ..." lines in Race/TGTTOS | removed |
| Sound | results sting | bell/orb per place, big_success on 1st | one big_success (vol 0.5) / vanilla toast fallback |

## Changes
- plugin-src/com/mcm/api/McmFx.java placementReveal: all overloads kept (same signatures). Now shows one red bold "Game Over!" title + big_success sting, keeps winner fireworks/celebrate, no chat lines, `chat`/`details` args ignored; `after` runs ~3 s later (8 ticks in fast-test), next tick when no keys. Private reveal() replaced by gameOver().
- plugin-src/com/mcm/MinecraftMondayPlugin.java ~2343: revealTicks now 60 (was (n-1)*50+60) so the 20 s standings hold stays right.
- McmFx.roundOver(players, subtitle) added (new public static, no existing signature changed); called from the core between sub-rounds, chat line kept.
- Built core, copied to plugins/MinecraftMondayCore.jar and plugins/update/MinecraftMondayCore.jar. Race/TGTTOS jars need no rebuild (API unchanged).

## Moment table (rest of core scope)
Sources: ANIMATIONS.md (C1-C18), coin_feedback/R1+R2, endgame_chat/NOTES.md + frames 01/04 (viewed), sounds/event/notes.md.
| Moment | MCC | Ours (file) | Verdict |
|---|---|---|---|
| Game intro card | full-screen logo card, rules cards ("YOU EARN COINS FROM"), no VOD timing | McmFx.titleCard gold bold title + "Round X of Y", chime; chat name + "Game Coins (xN)" + 20 s tips briefing (MinecraftMondayPlugin ~4800, 5041) | keep: no verified MCC chat intro text, pack has no logo glyph cards |
| Pre-game / pre-round countdown | aqua "Starting in" label + small number, `mcc.countdown` tick, no GO! title, `mcc.go` | McmFx.countdownTitle / Countdown (already matches, C4/C5 notes) | keep |
| Coin chat line | `[+N<coin>] text`, white digits, gold coin, others see skull | CoinFeedback.chatLine (same) | keep |
| Coin sound | `mcc.ui.coins_small` ding; kill = ding + xp orb | CoinFeedback.ding/killChime (same) | keep |
| Elimination graphic | tiered swords box | CoinFeedback banner | keep (owner) |
| Round over (core sub-rounds) | red "Round Over!" title, HUD "NEXT ROUND IN" | only a yellow chat line | change: added McmFx.roundOver (red bold title) shown with the existing chat line (MinecraftMondayPlugin ~2273) |
| Game end | red "Game Over!" title then chat recap | 3rd/2nd/1st reveal | changed (see above) |
| End recap chat | Each team scored / Best players in your team / Top 5 / New Record! / event standings, tab-aligned rows, `total<coin> (base<coin> x 2.5)` | EndGameRecap.print builds exactly this order and format (checked against frames 01 and 04) | keep. Differences are tiny: MCC headers do not look bold (we use white bold), record line has a trophy icon |
| Intermission / lobby | not in archive | "Next event (X) starting in N s", "Head to the vote!" | keep (no evidence) |
| Decision Dome vote | logo on team burst, "Teleporting soon...", lock-in riser | DomeSession: gold title + "Teleporting soon...", glass fence sounds, toast sound; `mcc.lock_in` exists in pack but not used by the dome (not changed: no VOD timing for when it plays) | keep |
| Championship end | not verified | "Championship complete!", Champions line, WINS! title, toast, podium (announceChampion ~2457) | keep (no evidence) |

## Not done / unverified
- No new VOD clips were pulled; the archive settled everything above or lacks evidence to justify changes.
- Dome `mcc.lock_in` use, MCC championship-winner chat wording and the MCC game-intro chat text remain unverified.
- Pack lacks mcc.victory.end (MCC's quieter game-over sting, 9 s, in archive sounds/victory/game_end.ogg); big_success used instead. No pack edits made.
- Whether MCC also shows "Round Over!" for rounds: not confirmed; the reveal is used only at game end.
- Not tested in-game.
