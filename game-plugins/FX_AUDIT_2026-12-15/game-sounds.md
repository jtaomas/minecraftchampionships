# Game-specific sounds (2026-12-15)

35 new pack sounds, events `mcc.<game>.<moment>` in `BlockShowdown_Pack.zip` (files `assets/mcc/sounds/game/<game>/<moment>.ogg`, sound name `mcc:game/<game>/<moment>`).
Tools: `resourcepack/src/gs_lib.py` (synth toolkit), `make_game_sounds.py` (deterministic generator, writes `resourcepack/sounds_game/`), `add_game_sounds.py` (idempotent pack writer + verifier; 167 events, all files present).
Format: mono Ogg Vorbis 44.1 kHz, 0.25-4.6 s (most under 2 s), loudest-400 ms RMS about -15 dBFS, peaks -1.5 to -6 dBFS.
Wiring uses `McmFx.packSound` (or `p.playSound` gated on `McmFx.hasPack` for positional sounds); non-pack players keep the old vanilla fallback unless noted.

## Honest note on references
The VODs are broadcast/Admin-POV mixes (music, crowd, voice) so no cue could be isolated; spectrograms and frame sheets were used for timing and character only (SOURCES.md in `game-plugins/research/mcc_archive/sounds/vod_refs/`). Every sound is synthesized. Only measured data used directly: the Rocket Spleef blast spectrum (averaged over 14 blasts, music subtracted), shrink boom length/pitch, HITW wall rumble band, and the 0.5 s on/off shrink-warning rhythm. `battle_box/wool_place` layers a low-level real `cake_sponge.ogg` from the MCC archive. Meltdown, Build Mart and Parkour Warrior windows were located by frame sheets only (best guess); no clear isolated cue found.
Source video used: about 55 of 60 min.

## Sounds
| Event | MCC moment | Reference | Made how | Wired at |
|---|---|---|---|---|
| mcc.dodgebolt.arrow_shot | bow release | Pride 2026 2:50:23 | filtered noise twang + short pluck | DodgeboltGame.java:1520 |
| mcc.dodgebolt.arrow_hit | arrow hits player | same | sharp crack + body thump | :884 |
| mcc.dodgebolt.lava_fall | eliminated into lava | Mash Up 2:46:18 | falling sweep + sizzle | :883 |
| mcc.dodgebolt.player_out | player out | same | descending brass-ish stab | :885 |
| mcc.dodgebolt.player_out_self | you are out | - | softer low version | :921 |
| mcc.dodgebolt.arrow_stick | arrow hits block | - | short thunk | :1568 (pack only) |
| mcc.dodgebolt.arrow_pickup | arrow pickup | - | bright pluck up | :1487 |
| mcc.dodgebolt.arrow_spawn | arrow spawns | - | shimmer | :1076 |
| mcc.dodgebolt.shrink_warning | red ring blink | Pride 2:48:23 | 0.57 s pulsed tone, matches 0.5 s on/off | :1003, :1023 |
| mcc.dodgebolt.shrink | floor drops | Pride 2:48:23 | 125->52 Hz boom (~1.7 s) + crack, rubble, reverb | :1010 |
| mcc.dodgebolt.round_start | round GO | Pride 2:50:23 | brass hit + riser | :487 |
| mcc.dodgebolt.round_win | round won | - | major brass fanfare | :603, :609 |
| mcc.dodgebolt.round_lose | round lost | - | falling minor phrase | :605 |
| mcc.dodgebolt.match_point | match point | - | tolling bell + brass | :614 |
| mcc.dodgebolt.last_standing | one left | - | tense rising sting | :567 |
| mcc.dodgebolt.champion | champion | Pride 2:58:30 | additive brass fanfare, bells, crowd | :801 |
| mcc.battle_box.gate_open | gates open | Pride 2:32:08 | crack/shatter + horn stab | BattleBoxGame.java:984, :1008 |
| mcc.battle_box.wool_place | wool placed | - | soft thud + real cake_sponge layer | :946 (GameListener.java:143) |
| mcc.battle_box.wool_fill | centre filled | - | rising chime | :1136, :1137 |
| mcc.survival_games.border_siren | border warning | Snow Down 0:15:10 | swept siren (2.8 s cap) | SurvivalGamesGame.java:1103 |
| mcc.survival_games.border_shrink | border shrinks | same | low rumble sweep (3.0 s cap) | :1121 |
| mcc.survival_games.airdrop_incoming | drop announced | - | whistle + chime | :1436 |
| mcc.survival_games.airdrop_land | drop lands | Snow Down 0:14:20 | impact + dust | :1467 (pack only) |
| mcc.survival_games.crate_open | crate opened | - | latch + sparkle | :1583 |
| mcc.meltdown.heater_place | heater placed | - | ignition whoosh | Md15Combat.java:262 |
| mcc.meltdown.heater_break | heater broken | - | metal smash/pickup | :278, :284 |
| mcc.meltdown.coin_crate | coin crate | Pride 1:35:20 | coin clatter + chime | Md15Crates.java:354 |
| mcc.meltdown.door_close | door shut | Pride 1:35:55 | heavy slam + latch | Md15Meltdown.java:398 |
| mcc.hole_in_the_wall.wall_pass | wall passes | Double Date 1:38:42 | 110-320 Hz band swell + air + sub, 1.5 s | HoleInTheWallGame.java:773 (no fallback) |
| mcc.parkour_warrior.medal | medal earned | - | bright bell, pitch by tier (0.86 / 1.0 / 1.14 / 1.3) | ParkourWarriorGame.java:825 (no fallback) |
| mcc.build_mart.build_complete | build done | Pride 0:12:45 | chime run, pitch 1.12 for gold | BuildMartGame.java:916 |
| mcc.build_mart.golden_build | golden build | - | brighter sparkle | :1430 |
| mcc.rocket_spleef.rocket_launch | rocket fired | - | whoosh + ignition | RocketSpleefGame.java:582 |
| mcc.rocket_spleef.rocket_explode | blast | MCC 33 0:14:16 | noise shaped to measured blast spectrum, crack, sub, debris | :639 |
| mcc.rocket_spleef.tnt_time | TNT time | - | ticking alarm | :509 |

Changed plugins (jars in `plugins/` and `plugins/update/`): McmDodgebolt, McmBattleBox, McmSurvivalGames, McmMeltdown, McmHoleInTheWall, McmParkourWarrior, McmBuildMart, McmRocketSpleef. Line numbers as of the last grep; later edits may shift them. Rocket Spleef sounds are partly invented (references only gave blast spectrum). Not verified by listening.
