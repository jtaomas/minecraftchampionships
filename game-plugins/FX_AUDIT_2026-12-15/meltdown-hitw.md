# FX audit 2026-12-15: Meltdown + Hole in the Wall (agent meltdown-hitw)

Sources: `mcc_archive/meltdown/` (notes.md, frames mcc26_*), `mcc_archive/hole_in_the_wall/hitw-1` (frames 011252, 011316, 020415, 020525), `hitw-2/notes.md`, `sounds/event/` (shared cues). No new VOD clips downloaded.
The archive holds no MCC audio for either game (event pack has no Meltdown/HITW-specific cues, see `sounds/event/MANIFEST.json`). Sound verdicts therefore rest on the shared MCC cues (`mcc.countdown`, `mcc.go`, `mcc.death`, `mcc.victory.win`) and on the imported `mcc15:md.*` pack sounds.

## Meltdown (mcc15 package)
| Moment | MCC (source) | Ours now | Verdict |
|---|---|---|---|
| Tutorial texts | 5 chat blocks, exact wording (notes s.11, tutorial crops) | `Md15Game` TUTORIAL, same wording | keep |
| Countdown | `Starting in 6..1` title, tick per number (shared `mcc.countdown`) | title ok; vanilla note hat every second (Md15Game:~684) | change: `mcc.countdown` for last 3, vanilla fallback |
| Release | entrance sting | `md.meltdown_entrance` | keep |
| Capture crates accessible | `[▶] Capture crates are now accessible!` aqua bold (frame 015605) | green bold | change: aqua bold (Md15Meltdown:167,179) |
| Doors inner ring / core open | aqua bold (frame 015730) | aqua bold + piston | keep |
| Room meltdown alert | `[▶] ROOM MELTDOWN ALERT! Melting has begun.` red bold + gold (015615); alarm | same text/colours; `md.meltdown_alarm_start`/loop | keep |
| Full meltdown | `FULL MELTDOWN IMMINENT!` bright red bold, rest white (015925) | dark red bold + gold text | change: `§c§l` + `§f` (Md15Meltdown:183) |
| Doors closing | no ref sound | iron trapdoor close / piston | keep |
| Freeze (victim) | frozen sting | `md.meltdown_frozen` | keep |
| Freeze (bystanders) | no ref; pack has positional hit | nothing but the ding | change: positional `md.freeze_hit_3d` (glass fallback) via new `Md15Game.worldSound` (Md15Combat:~135) |
| Freeze chat | `[▶] X was frozen by Y`; `[+25] You froze X!` | same (core ding/banner) | keep |
| Thaw | no ref | THAWED title + extinguish | keep (house text, not clearly worse) |
| Heater place/break/cooldown | no ref audio; chat not documented | house lines | keep (rules just changed, text/sound only) |
| Telepickaxe | `[▶] X has claimed your team's telepickaxe.` / `took the telepickaxe.` | identical | keep |
| Coin crate | no ref | orb pickup + core coin ding | keep |
| Shatter (team wiped) | `X shattered into a thousand pieces` | same text; vanilla glass | change: pack `md.shatter_3d` positional, glass fallback (Md15Combat:~470) |
| Team wiped | `[☠☠☠] Team have all been eliminated!`; lockout sound | same text; 3 bass notes | change: `md.meltdown_frozen` for the team (bass fallback) |
| Lava / door elimination | `X fell into molten lava`, `X's ice block crushed them in a fall` | same; ELIMINATED banner kept (owner) | text keep; sound change: `mcc.death` (burn fallback) |
| Players remain | `[▶] Only N players remain!`, 30/20/10 | same | keep |
| Overtime | no ref | chat only | change: alarm sting (pack/bell) |
| Round end | big red `Round Over!`; `[Meltdown]: The survivors of this round are A, B and C!` (015935) | gold `ROUND OVER` + reason subtitle; `[▶] The survivors...` | change: red `Round Over!`, no subtitle; `[Meltdown]` gold tag; survivors get `md.room_clear` (toast fallback) |
| Game end / recap | core recap | core | keep |

## Hole in the Wall
| Moment | MCC (source) | Ours now | Verdict |
|---|---|---|---|
| Countdown | `Starting in` + `> n <`, tick | title ok; vanilla hat | change: `mcc.countdown` last 3 |
| Round start | no GO title; release cue | level-up | change: `mcc.go` (level-up fallback) |
| Wall coming | no text/sound ref | piston + action bar | keep |
| Difficulty/speed/shrink | red `⚠ Wall difficulty increased! / Wall speed increased! / Platform shrinking!` (020415) | same | keep |
| New wall type | aqua `Wall Type appearing:` title + `New Wall Type!` / `↳ Waltz: Moves by two blocks at a time.` (011252) | same | keep |
| Knocked off | `[+n⛁] [☠] X got yeeted by a moving wall.` etc.; death sound | 8 lines, hurt sound | change: `mcc.death`; added "was too swole for the wall.", "is still falling to this day.", "didn't quite stick the landing." |
| Team out | `Team was eliminated.`, then `Your team was eliminated, you achieved 2nd Place!` + `Name, you achieved 2nd Place!` (011316) | first and last only | change: added the personal team line (HoleInTheWallGame eliminate) |
| Last standing | `Only 3 players remain!` | same (2..5) | keep |
| Round end | red `Round Over!`, `The winner of this round is X!` | same | text keep; sound: survivors `mcc.victory.win` (quiet), others toast |
| Game end | core recap | core | keep |

## Changes
- `Meltdown/.../mcc15/Md15Game.java`: countdown tick (~684), survivors line + `Round Over!` + room_clear (~766-780), overtime alarm (~985), new helper `worldSound`.
- `Md15Meltdown.java`:167,179,183 colours.
- `Md15Combat.java`: positional freeze hit (~135), team lockout sting (~425), shatter (~470), `mcc.death` on elimination (~485).
- `HoleInTheWall/.../HoleInTheWallGame.java`: countdown (~417), release cue (~495), death sound + lines (~943-966), team-out line (~980), round-end sound (~1336).
- Built; jars copied to `plugins/` and `plugins/update/` (McmMeltdown.jar, McmHoleInTheWall.jar).

## Core-helper requests
None required. (Optional: a shared `McmFx.worldPackSound(Location, key, fallback, range)`, like the new `Md15Game.worldSound`.)

## Missing pack sounds
None required. `mcc.victory.small_success` would suit HITW round end (file `sounds/event/victory/small_success.ogg` exists in the archive, not in the pack). `md.music` and `md.freeze_bow_fire` exist in the pack but are not wired (Meltdown music is not in my scope; bow-fire left to vanilla bow sound because no MCC reference).

## Could not verify
- Any actual MCC Meltdown/HITW audio (heater, crate, door, wall pass); no reference exists in the archive. Not played in-game; compile-checked only.
- Whether the `Your team was eliminated` line goes to teammates eliminated earlier (assumed yes) and that its place counts teams, not players.
- `md.*` sounds come from the Bedrock 15th-anniversary PvE Meltdown, not the event; used because they are the closest available.

## VOD clips used
None new. Frames from existing archive only.
