# FX audit: Survival Games + Sky Battle (agent "survival", 2026-12-15)

Sources: archive only (no new VODs). sg-2 frames 024355 (grace end), 024855 (border), 020740 (airdrop looted, kill feed), sg-2/sb-1/sb-2 notes, endgame_chat contact sheet (RSR/TCC, generic MCC round-end chat).

## Survival Games (SurvivalGamesGame.java)
| Moment | MCC | Ours before | Verdict |
|---|---|---|---|
| Countdown | "GAME STARTING IN" bar, ticks | core countdownTitle + hat tick | keep |
| Grace start | go sound | dragon growl, long "GO!" line | change sound to mcc.go (growl fallback); line kept (unverified in MCC) |
| Grace end | red `[⚠] The grace period has ended. PvP enabled!` | "Grace period has ended! PvP is now ENABLED!" + invented "Coins this round" line | change: exact MCC line; coin line removed |
| Border warn | red `[⚠] The border will start shrinking in 30 seconds.` | grey `[!]` text | change: all red, `[⚠]` |
| Border shrink | red `[⚠] The border is shrinking!` | grey `[!]` | change (final shrink wording kept, unverified) |
| Airdrop incoming/landed/looted | `Airdrop incoming/landed/looted by <name> N blocks from you!` (aqua, per-player distance) | global broadcast with coordinates, "COIN CRATE" wording | change: per-player distance lines (lines ~1420, 1455, 1575, helper airdropChat); titles/sounds kept |
| Team eliminated | `<Team> was eliminated!` | "has been eliminated! (N teams remaining)" | change wording |
| Team out placement | `Your team was eliminated, you achieved 3rd Place!` | missing | added to every member |
| Milestone | `Only N players remain!` (5..2) | missing | added |
| Round winner | cyan `The winner of this round is <team>!` | white | changed to aqua |
| Last stand / height limit / overtime / middle refill | not in archive frames | ours | keep (refill line shortened to `[⚠]` style) |
| Kill/death lines, kill sound, game over, recap | core (CoinFeedback, McmFx) | | not touched |

## Sky Battle (MccSkyBattleGame.java)
| Moment | Verdict |
|---|---|
| Countdown, mcc.go, border banners, height-limit warnings, overtime, PLAYERS REMAIN milestones | keep (already MCC-like) |
| Victim sound | now mcc.death pack sound (item-break fallback) |
| Team out | added `Your team was eliminated, you achieved Nth Place!` to members |
| Round end chat | "Round N over! X wins" replaced with cyan `The winner of this round is <team>!`; winner members get `you achieved 1st Place!`; sound now mcc.victory.big_success @0.5 (toast fallback) |

## Core-helper requests
- McmFx.teamEliminated could use MCC wording `<Team> was eliminated!` with the same `[☠]` icon (SB still calls it).
- Shared "Only N players remain!" and "you achieved Nth Place!" lines would fit core for all elimination games.

## Missing pack sounds
Border-shrink siren/toast sound, airdrop landed/looted, crate-break chime, last-stand heartbeat: none in the pack or archive sounds/event (nearest: gameplay/chest_open, timer_10/20/30, sparkle in sounds/event). Vanilla used.

## Not verified
Exact airdrop prefix glyph (used [✉]), colour of milestone lines, grace-start chat, last-stand/overtime chat. No new VOD clips.

Builds: McmSurvivalGames.jar and McmSkyBattleMcc.jar copied to plugins/ and plugins/update/.
