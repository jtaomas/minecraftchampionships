# FX audit: misc (Rocket Spleef, Bingo, Parkour Tag, Parkour Warrior, Build Mart), 2026-12-15

Sources: archive notes only (rsr-1/rsr-2 notes, endgame_chat/NOTES.md, pt-2/notes.md, pw-1/notes.md, bm-2/notes.md, coin_feedback/R1_ARCHIVE.md). No new VOD clips were downloaded. Pack sounds available: mcc.countdown, mcc.go, mcc.death, mcc.victory.win, mcc.victory.big_success, mcc.ui.score, mcc.crowd.cheer, mcc.ar.*.
Bingo but Fast is not an MCC game (house rules), so there is no MCC reference; only the shared countdown/go/full-card sounds were aligned.

## Rocket Spleef Rush (RocketSpleefGame.java)
| Moment | MCC | Ours before | Verdict |
|---|---|---|---|
| Countdown | cyan "Dropping in" + 5..1, tick | title ok, vanilla hat | CHANGED: pack mcc.countdown (hat fallback) ~l.438 |
| Floor opens | release cue | dragon flap | CHANGED: + mcc.go ~l.480 |
| Elimination line | `[+3] <icon> X was eliminated by Y!` / `fell off the map and eliminated themselves!` | same wording | keep |
| Team wiped | `<Team> was eliminated.` | `<Team> have all been eliminated!` | CHANGED: team-colour, MCC wording ~l.776 |
| Victim | `<Name>, you achieved 36th Place!` / `Your team was eliminated, you achieved 3rd Place!` | missing | CHANGED: added (private chat) |
| Milestone | `Only 3 players remain!`, `Only 2 players remain!` | missing | CHANGED: added at 3 and 2 (only if start >3) |
| Victim sound | early_elimination | wither spawn | CHANGED: pack mcc.death (wither fallback) |
| Round end | achieved Place lines, then cyan `The winner of this round is X!` | white/yellow | CHANGED: cyan, place lines for survivors; mcc.victory.win to survivors |
| Overtime, TNT time, kill banner, recaps | | | keep (banner stays per owner) |

## Bingo but Fast (BingoGame.java)
House game. CHANGED only the shared cues: countdown tick -> mcc.countdown, start -> mcc.go, full card -> mcc.victory.big_success (vanilla fallbacks kept). Claim/line messages, titles and timer calls kept. Coin code untouched.

## Parkour Tag (ParkourTagGame.java; map classes untouched)
Hunter announcement (`X is going to hunt the opposing team this round. They can hunt N more times.`), survival lines (aqua every 10 s), `You got tagged! You survived for N seconds.`, `Tagged!/Hunted!/Survivor!` overlays, coin reason strings: all already match MCC, kept.
CHANGED: tag line `X was tagged by Y` no longer has the made-up `(N left)`; sounds: countdown -> mcc.countdown, RUN and HUNT -> mcc.go, tagged victim -> mcc.death, survivor/hunter-cleared -> mcc.victory.win (vanilla fallbacks kept); NEW chat block after round overlays: `Here are the winners of the round!` + team names (match winner = first full clear, else more survivors), `Here are the survivors of the round.` + names or `No one survived the round.` The per-arena summary lines stay.

## Parkour Warrior (ParkourWarriorGame.java, live jar McmParkourWarrior)
CHANGED: hub-format challenge chat is now `You completed <name> and earned a STONE/BRONZE/SILVER/GOLD medal!` (main = stone, bonus tracks 1/2/3); fall line is `You fell. Returning to last checkpoint.`; course-complete sound -> mcc.victory.win. Kept: `Spawn point updated` gold action bar, zone-complete line, COURSE COMPLETED banner, linear-format `You completed Stage X-Y (Name)!` (matches the older MCC wording).

## Build Mart (BuildMartGame.java)
CHANGED: own team gets `Your team was 6th to complete <build>` (MCC), everyone else gets `<team> were 5th to complete <build>` (previously one global "completed X! (Nx)" line that also hit the own team); countdown/go pack sounds. Kept: BUILD COMPLETED! banner, golden build lines, timer broadcasts, Employee of the Month recap.

## Core-helper requests
None. (Optional: a McmFx helper for "countdown tick + go" pack sounds so each game does not repeat the packSound/fallback pair.)

## Missing pack sounds (MCC event names, take from archive sounds/event + mcc_java_pack_1_18 sounds.json)
games.global.score.early_elimination (RSR/PT eliminated), games.global.score.team_eliminated, games.global.objective.objective_completed (PW medal / Build Mart build complete), point_unlock, ui.coin_receive. Which cue MCC fires for PW medals and BM completion is not documented in the archive.

## Could not verify
Nothing compiled in-game. MCC milestone counts for "N players remain" (only 3/2 and a +30 "7 players remain" were seen), Parkour Tag winners/survivors exact ordering and colours, PW medal word colours, Build Mart chat colours, Bingo (no reference).

## VOD clips used
None new.
