# Coin balance after MCC 1 (results/mcc1.json)

Base = paid coins / game multiplier. Per-player figures are over players who earned coins in that game (Ace Race: a one-player test run). The `round` field in mcc1.json is always 1, so rounds were inferred from payment counts (TGTTOS and Race were about 7 rounds).

## Analysis (before)

| Game | Mult | Players | Base total | Avg / player | Median | Min | Max | Main reasons (base coins) |
|---|---|---|---|---|---|---|---|---|
| Hunger Games (SG) | 1.0 | 37 | 10075 | 272 | 257 | 145 | 579 | team placement 4750, kills 2277, crates 358 |
| Race | 1.5 | 38 | 14765 | 389 | 376 | 19 | 833 | finish places ~12400, team finished 1847, line bonus ~300 |
| Sky Blockle | 1.5 | 37 | 9583 | 259 | 210 | 10 | 710 | kills 1400, survive-end 1100, survive-death ~6900 |
| Hole in the Wall | 1.5 | 36 | 7779 | 216 | 198 | 30 | 427 | walls 3293, outlive ~3900, placement 510 |
| TGTTOS | 2.0 | 36 | 14093 | 392 | 363 | 34 | 791 | finish place 12242, team 1850 |
| Rocket Spleef | 2.0 | 35 | 5963 | 170 | 168 | 8 | 371 | outlive 5343, kills 320, survive 300 |
| Bingo | 2.0 | 33 | 6133 | 186 | 176 | 65 | 436 | squares 4433, lines 1700 |
| Battle Box | 2.0 | 33 | 8290 | 251 | 245 | 40 | 530 | round wins 4880, kills 2090, byes 1320 |
| **Parkour Warrior** | 2.5 | 31 | **2500** | **81** | 73 | 37 | 175 | checkpoints only (454 pays, ~5.5 each); nobody finished the course |
| Parkour Tag | 2.5 | 31 | 7024 | 227 | 235 | 10 | 439 | team clear pool 3690, hunter clear 1127, survive 836, outlast 780 |
| Build Mart | 2.5 | 24 | 3284 | 137 | 142 | 72 | 198 | builds ~2600, unfinished 508 |
| Ace Race | 3.0 | 1 | 700 | (test) | | | | not touched (other agent) |
| Dodgebolt / Decision Dome | | | 0 | | | | | no coins by design |

Target: about 250 base coins per player per game (range 225-300), the MCC range (see COINS.md "Other games" table: normal team 100-450). Parkour Warrior was 3x below, Rocket Spleef, Build Mart and Bingo 25-45% below, Race and TGTTOS 55% above. SG, Sky Blockle, Battle Box, Parkour Tag and HITW were close and mostly left alone.

## Changes (live `plugins/Mcm<Game>/config.yml` and `game-plugins/<Game>/src/main/resources/config.yml`)

| Game | Key | Before | After | Expected avg / player |
|---|---|---|---|---|
| Parkour Warrior | `coins.main` | 4 | 12 | 81 -> ~250 (x3.1 on everything) |
| | `coins.bonus.bronze / silver / gold` | 4 / 6 / 8 | 12 / 18 / 24 | |
| | `coins.ending.easy / medium / hard` | 10 / 20 / 40 | 30 / 60 / 100 | |
| | `coins.course.mcc6_full.checkpoints` (and `mcc10_full`, live only) | 4,5,6,7,8 per stage | 12,15,19,22,25 per stage | all 23 = 431 |
| | `coins.course.*.finish` | 40 | 100 | full run 531 |
| Rocket Spleef | `coins.outlive` | 3 | 4.5 | 170 -> ~255 |
| | `coins.elimination` | 10 | 20 | |
| Bingo | `coins.bingo-tier` | [40,55,70,85] | [55,75,100,120] | 186 -> ~240 (lines unchanged at 200/100, MCC) |
| Build Mart | `coins.per-build` | 30 | 50 | 137 -> ~228 |
| | `coins.min-per-build` | 10 | 15 | |
| | `coins.gold-bonus` | 30 | 50 | (decay 2 unchanged) |
| Hole in the Wall | `coins.wall` | 2 | 3 | 216 -> ~256 |
| Race | `coins.finish-first` | 40 | 32 | 389 -> ~310 |
| | `coins.top10-bonus` | [80..35] | [64,60,56,52,48,44,40,36,32,28] | |
| TGTTOS | `coins.finish-first` | 40 | 32 | 392 -> ~315 (7 rounds; the config now has 9 rounds, so about 400) |
| | `coins.top10-bonus` | [80..35] | [64,60,56,52,48,44,40,36,32,28] | |

Unchanged: Survival Games (272), Sky Blockle (259), Battle Box (251), Parkour Tag (227), Ace Race, Dodgebolt, Decision Dome. Team pools, lines and line bonuses kept at MCC values.

## Notes

- Spread: ratios max/avg stay about 2-3x (the same shape as before); the Parkour Warrior spread (37-175, 4.7x) is unchanged in proportion. Floors in Race/Sky Blockle/Rocket Spleef (10-30 coins) come from players who died or finished late, not from config values.
- Parkour Warrior: nobody completed the course, so the `finish` / ending values (100) only matter for strong runners. Most coins come from checkpoints, which now scale about x3.
- `rounds: 9` in Race and TGTTOS (owner decision) raises their totals over a 7-round run; if 9 rounds is final, lower `finish-first` further (about 26) if players find them too rich.
- Parkour Tag round times are not touched; no key was changed in McmParkourTag.
- No hard-coded values found without a config key for these games. Configs were edited only; jars were not rebuilt, so the plugins must be reloaded or restarted for the live files to take effect.
