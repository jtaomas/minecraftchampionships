# Coin audit: our coin rules vs real MCC (2026-12-15)

This audit only reads and reports. It changes no code or configs.

**Sources:**
- Our rules: live `plugins/Mcm*/config.yml`, the game sources under `game-plugins/*/src`, the core (`plugin-src/com/mcm/TeamScoring.java`, `MinecraftMondayPlugin.java`), `COINS.md` and `COIN_BALANCE_MCC1.md`.
- Real MCC rules: `mcchampionship.wiki.gg`, re-read today for TGTTOSAWAF, Coin, Hole in the Wall, Rocket Spleef Rush, Bingo but Fast, Survival Games, Parkour Warrior, Ace Race, Battle Box, Sky Battle, Parkour Tag, Meltdown and Build Mart. They agree with `research/mcc_official_scoring_2026-12-01.md`, which was taken from the official rules pages.
- What was actually paid: `plugins/MinecraftMondayCore/results/mcc1-4.json`. Each payment is turned back into **base coins**:
  - We take `raw` (the coins before the short-team boost and the ELO nerf, as MCC 4 records it), or else `coins / (boost x nerf)`, and divide it by the game's event multiplier.
  - "Avg" and "spread" are over the players who earned anything in that game.
  - MCC 1-3 have no `raw` field, so we use `coins / boost / nerf`. MCC 1-2 recorded neither boost nor nerf, so for them the figure is coins / multiplier.

**Reference point.** MCC tunes its games to roughly **250 base coins per player at 40 players / 10 teams**. Our events have **27-31 players in 8-9 teams**.

## 0. What changes when the player count drops from 40 to ~30

Real MCC values are fixed numbers made for 40 players and 10 teams. At our size they drift in three predictable ways, and almost every "weird multiplier" in our configs is an undocumented patch for one of them:

| Kind of rule | Examples | What happens at ~30 players / 8 teams |
|---|---|---|
| **Fixed per-place ladders, made for 40** | TGTTOS/Race finish 40 −1, Ace Race 400 −10, top-10 bonuses | The bottom of the ladder is never used, so the **average per player goes up**. A ladder that we shortened ourselves (e.g. 21 −1) drops the tail to **0** instead. |
| **"Outlive" coins** (N per death while you are alive) | SG 3, Sky Battle 2, HITW 2, Rocket Spleef 3 | The total grows with N², so each player gets about (N−1)/39 of MCC: **x0.72 at 29 players**. These games come out underpaid. |
| **Team-placement tables of 10** | SG 650..330, Sky Battle 65..5, Meltdown 210..30, Grid Runners | Only the top 8 values are used. The cheapest places drop out, so these games come out **overpaid** (Meltdown x3 rounds). |
| **Round counts tied to the team count** | Battle Box / Parkour Tag (round robin: teams − 1 rounds) | 8 teams play 7 rounds instead of MCC's 9, so they pay **x0.78** of MCC. |
| **Our own extra rounds** | TGTTOS 9 rounds (MCC 6), Race 8 | They pay **x1.5 / x1.33** of MCC. |

The balance passes (x0.6, x0.8, x1.1, x1.25, x1.4-1.5, x0.75) each treated one of these symptoms by editing per-action numbers. That made the configs unreadable: half of them say `[MCC]` next to non-MCC numbers.

---

## 1. TGTTOS (`tgttos`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/TGTTOSAWAF), 6 rounds:
- Finish: 1st 40, then 1 less per place.
- Top-10 bonus: 80, 75, 70, 65, 60, 55, 50, 45, 40, 35.
- First 4 whole teams: 100 / 75 / 50 / 25, shared.

**2. Ours** (`plugins/McmTgttos/config.yml`), 9 rounds:
- **Before (MCC 4):** finish 21 −1/place with a minimum of 0, so **places 22+ got nothing**. Top 10 41..18, team 52/39/26/13. That is MCC x0.867 ("9 rounds should pay 1.3x MCC", 12-01) and then x0.6 (owner, 12-11).
  - A short-lived 12-15 version was "16, −0.5/place, min 1".
- **Now:** `finish-first: field`. 1st gets the number of racers, then 1 less per place, minimum 1 (`Tgttos/.../Settings.java:79-84`, `placementPoints` at `:131-135`, used in `TgttosGame.java:1025`). Top 10 and team bonus are still the x0.6 values.
- Team pool: the bonus is paid as `round(pool/4)` per online member (`TgttosGame.java:1095-1098`), so each share is rounded to a whole coin (13/4 → 3).
- Checkpoints and line bonus are off.

**3. Paid** (base per player):

| Event | Avg | Med | Max | Min | Top/bottom | Bottom half's share |
|---|---|---|---|---|---|---|
| MCC 1 | 385 | | 791 | 34 | | 27% |
| MCC 2 | 406 | | 920 | 50 | | 29% |
| MCC 3 | 394 | | 803 | 89 | | 31% |
| MCC 4 (x0.6, 21-ladder) | 210 | 178 | 508 | 14 | **36x** | 27% |

- **MCC 4 cliff, measured:** all 9 rounds paid exactly 21 finish places, with 28 players, so about **7 finishers per round got 0**.
- Finish coins are 81-84% of the game.

**4. Problems:**
- The 0-coin cliff (now fixed).
- The x0.867 × x0.6 stack is a "magic" 0.52 on top-10 and team bonuses.
- The top-10 bonus (41 for 1st) is now worth more than the finish ladder (28 for 1st), so for the top 10 the game is mostly a bonus table.
- Race uses x0.8 for the same thing (see Race).

**5. Verdict:**
- The new dynamic finish rule is **better than both** our old ladder and MCC's fixed 40. It keeps MCC's shape (last finisher gets 1) at any player count.
- Replace the x0.6 hack with an explicit rounds rule: **every per-round value × 6 / rounds played**, the same idea as Survival Games' `scale-for-multi-round`.
  - At 9 rounds that is x0.667: top 10 53..23, team 67/50/33/17, finish (N..1) x0.667, or leave finish unscaled.
  - Projected at 29 players: about **260/player**.
  - Then the config can say "MCC values, scaled for 9 rounds", which is true.

## 2. Race (`race`, elytra/boat; OURS, modelled on TGTTOS)

**1. MCC:** none. Race is a house game, and TGTTOS is its model. Foot Race (MCC 1-6) paid 500 −12.5/place.

**2. Ours** (`plugins/McmRace/config.yml`; `Race/.../Settings.java:86-96`), 8 rounds:
- Finish: before 28 −1/place, min 0. **Now** the same field rule as TGTTOS.
- Top 10 55..24, team 70/52/34/18. That is MCC x0.867 × **x0.8** (owner 12-11).
- Line bonus 5/15, cap 75 per round (OURS).

**3. Paid:**

| Event | Avg | Max | Min | Top/bottom | Bottom half's share |
|---|---|---|---|---|---|
| MCC 1 | 392 | 833 | 19 | 43x | 23% |
| MCC 2 | 135 | | | | |
| MCC 3 | 331 | 815 | **6** | 136x | 24% |
| MCC 4 | 280 (med 206) | 666 | 8 | 83x | **19%** |

- MCC 2 is an anomaly: only about 3 of 7 rounds produced placement payments.
- Race is the most top-heavy game we run: in MCC 4 the bottom half got 19%.

**4. Problems:**
- Same structure as TGTTOS, but with a *different* nerf (x0.8 vs x0.6) for the same reason (extra rounds). So the two near-identical games pay differently: MCC 4 Race 280 vs TGTTOS 210.
- The old 28-ladder had the same cliff risk above 28 players.

**5. Verdict:**
- Use the TGTTOS rule exactly: field finish, MCC top-10 and team values × 6 / rounds (8 rounds → x0.75). About 260/player.
- Drop the separate x0.8.
- The line bonus can stay as an OURS extra (it is small).

## 3. Ace Race (`acerace`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Ace_Race):
- Finish: 1st 400, 10 less per later finisher.
- Placement: 300 / 240 / 180 / 4th-9th 120 / 10th-14th 60 / 15th-19th 15.
- **Nothing for checkpoints or for not finishing.**

**2. Ours** (`plugins/McmAceRace/config.yml`; `AceRace/.../RaceScoring.java:20-80`):
- Finish and placement are MCC.
- **OURS: checkpoint 10 per checkpoint per lap, lap 10** (owner 12-04). That is up to 210 extra on Clouds 2 (2 laps × 10).
- COINS.md still says checkpoints are 0, which is stale.

**3. Paid (MCC 4 only):** avg **454**, med 513, max 910, min 40. **The highest-paying game of MCC 4.**
- Checkpoints + laps: 5,010 base = 38% of the game.
- Only 19 of 28 finished.
- Cosmetic: the finish chat line reads "You earned 1000 extra coins as a bonus!" for what is the finish payment x2.5.

**4. Problems:**
- The 400 −10 ladder is made for 40 racers. At 28 the last finisher still gets 130, so the average is inflated (all-finish model: 330/player before checkpoints).
- The OURS checkpoint coins then add about 170 per player.
- The result is about 1.8x a normal game, in what is usually a late (x2.5-x3) slot.

**5. Verdict:**
- MCC's rule is fine but needs field scaling: **1st = 10 × racers, −10 per place** (MCC at 40 → 400). The placement table can stay (it is top-19 only).
- Cut checkpoints to about 3-5 (or pay them only to non-finishers) so a DNF still earns something.
- Projected about 250. **Ace Race is the most overpaid game right now.**

## 4. Survival Games (`hungergames`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Survival_Games), one round:
- Kill 65, outlive 3, airdrop 180 shared.
- Team placement 650, 600, 560, 520, 480, 450, 420, 390, 360, 330.

**2. Ours:**
- MCC values, played over 3 rounds, with every award divided by the rounds played (`SurvivalGamesGame.java:2015-2022`, used at `:2038-2039`, placement at `:2130-2136`).
- Teams past 10th get the last value (`placementOrLast`).
- This is the only game that already scales cleanly for an extra round count.

**3. Paid:**

| Event | Avg | Top/bottom | Bottom half's share |
|---|---|---|---|
| MCC 1 | 271 | 4.0x | 38% |
| MCC 2 | 241 | | |
| MCC 3 | 240 | 3.6x | 35% |
| MCC 4 | 233 | 6.1x | 34% |

- Minimum 101-145: nobody leaves with nothing, because team placement (52%) is paid to everyone.

**4. Problems:**
- Minor. Outlive coins are worth x0.72 of MCC at 29 players, but placement makes up for it.
- The 8-team placement floor is 390 (MCC 330), so it is slightly richer than MCC per player.

**5. Verdict:** **Ours = MCC, keep.** This is the model for the other games: MCC values, scaled by an explicit, documented rule.

## 5. Battle Box (`battlebox`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Battle_Box), 9 rounds: elimination 15, round win 160 shared, draw 60 shared.

**2. Ours** (`plugins/McmBattleBox/config.yml`; `BattleBoxGame.java:169-172`):
- Elimination 17, win 175, draw 66: **x1.1** (owner 12-11, "Battle Box like nothing").
- Bye 88 (OURS, only with an odd team count).
- With 8 teams the round robin is **7 rounds**.

**3. Paid:**

| Event | Avg | Bottom half's share |
|---|---|---|
| MCC 1 | 254 | 30% |
| MCC 2 | 215 | 24% |
| MCC 3 | 206 | 34% |
| MCC 4 (x1.1) | 219 | 31% |

- Round wins are 69% of the game.

**4. Problems:**
- The underpay is **structural**: 7 rounds instead of 9 is x0.78. x1.1 only fixes half of that, and it is a magic number.
- Head-to-head short-team rule: a full team facing a trio gets the trio's x1.33 too (`TeamScoring.java:423-428`).

**5. Verdict:**
- Return to MCC 15/160/60 and **scale per-round values by 9 / rounds played** (7 rounds → x1.29). About 260.
- Ours is otherwise faithful.

## 6. Sky Battle (`mccskybattle`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Sky_Battle), 3 rounds:
- Outlive 2, kill 40, 50 split among survivors.
- Team placement 65, 55, 46, 37, 29, 22, 16, 12, 8, 5.

**2. Ours** (`plugins/McmSkyBattleMcc/config.yml`; `Settings.java:51-56`, paid at `MccSkyBattleGame.java:926, 936-938, 1024-1031`):
- **x1.25** on everything (owner 12-11): kill 50, outlive 2.5, survive 62, team 81..6.

**3. Paid:**

| Event | Avg | Min | Top/bottom | Bottom half's share |
|---|---|---|---|---|
| MCC 3 (MCC values) | 215 | 73 | 5.7x | 32% |
| MCC 4 (x1.25) | 222, max 562 | **4** | **160x** | 27% |

- Kills are about 40% of the game.

**4. Problems:**
- The deficit comes from **outlive coins scaling with N** (29 players → x0.72). The fix was put mostly on **kills**, which widened the spread: the best fighters gained most, and the bottom player got 4.

**5. Verdict:**
- Revert to MCC 40/2/50/65..5 and make outlive dynamic: **outlive = 2 × 39 / (players − 1)** (2.8 at 29). That gives back exactly what the smaller lobby removes, without rewarding kills more. About 250.

## 7. Hole in the Wall (`hitw`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Hole_in_the_Wall), 3 rounds: 2 per player who falls while you stand, 2 per wall, placement 100/70/30 (ties split).

**2. Ours** (`plugins/McmHoleInTheWall/config.yml`; `HoleInTheWallGame.java:85-86, 212-215`, walls at `:985-989`, placement at `:1283-1297`):
- Outlive 3, wall 3, placement 140/100/45: **x1.4-1.5** (owner 12-11).

**3. Paid:**

| Event | Avg | Min | Top/bottom | Bottom half's share |
|---|---|---|---|---|
| MCC 1 | 219 | | | |
| MCC 2 | 172 | | | |
| MCC 3 | 179 | 8 | 59x | 28% |
| MCC 4 (x1.5) | 269 | 27 | 23x | 30% |

- Walls about 40-44%, outlive about 45%, placement about 10%.

**4. Problems:**
- Same N-scaling of outlive coins as Sky Battle.
- Our wall speed curve (owner 12-07) also decides how many walls people survive, so the low pay is partly a gameplay effect.
- The x1.5 on placement made a 3-player table richer, which is the least balanced part.

**5. Verdict:**
- MCC values + dynamic outlive (2 × 39/(N−1)) gets about 210-220.
- If that is still low, raise **wall** coins (they reward everyone who survives) rather than placement.
- The x1.5 now overshoots: 269 in MCC 4.

## 8. Rocket Spleef (`rocketspleef`; old game, Rush coins)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Rocket_Spleef_Rush), 3 rounds: outlive 3, elimination 10, placement 150, 125, 110, 100, 90, 85, 80, 75, 70, 65 (top 10 only).

**2. Ours:** exactly MCC (`plugins/McmRocketSpleef/config.yml`; `RocketConfig.java:93-96`). The OURS sole-team bonus is off.

**3. Paid:**

| Event | Avg | Bottom half's share | Min |
|---|---|---|---|
| MCC 1 (older values) | 171 | | |
| MCC 3 | 249 | 25% | 34 |
| MCC 4 | 249 (med 191) | **17%** | 9 |

**4. Problems:**
- None in the values. It is top-heavy by design: the top-10 placement pays a third of our lobby instead of a quarter of MCC's, which balances out the outlive shortfall.

**5. Verdict:**
- **Ours = MCC, keep.** It already lands on target.
- If outlive scaling is adopted for all games, either leave Rocket Spleef out or accept about 300.

## 9. Bingo (`bingo`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Bingo_but_Fast), 10 minutes:
- Each square, as a team pool by claim order: 50 / 40 / 30 / 20 / 10, and 5 for the 6th-10th team.
- Lines: a team's first 4 lines 200 each, the rest 100 each.

**2. Ours** (`plugins/McmBingo/config.yml`; `Bingo/.../Settings.java:52-61`, `BingoGame.java:823-828`, pool / 4 at `:935-941`):
- Square 45 flat, with **125% for the 1st team and 100% for every later team** (owner 12-07: "a square never loses value").
- Lines 55 / 30.
- Several passes stacked: x2 → x0.75 → x0.75.

**3. Paid:**

| Event | Avg | Min | Top/bottom | Bottom half's share |
|---|---|---|---|---|
| MCC 1 | 188 | | | |
| MCC 2 | 311 | | | |
| MCC 3 | 305 | 15 | | 39% |
| MCC 4 | 249 | 129 | **2.7x (flattest game)** | 37% |

- Lines are only about 15% of the game.

**4. Problems:**
- MCC's design is inverted. In MCC, racing for a square and completing lines is what pays. Ours pays the 8th team almost the same as the 1st (100% vs 125%) and lines are worth about a quarter of MCC's.
- So Bingo rewards grinding the card, not winning it. It is the least competitive game we run.

**5. Verdict:**
- **MCC's rule is better.** Restore 50/40/30/20/10/5 and lines 200/100.
- Check one event; if it is still off, use a per-game weight (see global section) rather than re-tiering squares.

## 10. Meltdown (`meltdown15`, Laboratory)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Meltdown), 3 rounds:
- Crate 10 shared, freeze 25 (taken back if the player is thawed).
- Team placement 210, 190, 170, 150, 125, 100, 80, 60, 45, 30, each round.

**2. Ours** (`plugins/McmMeltdown/config.yml` `mcc15.coins`; read at `Md15Game.java:354-357`):
- MCC values plus OURS shatter 3.
- **The keys `room: 10` and `escape: 30` in the live config are never read by any code (dead config).**

**3. Paid (MCC 4):** avg **342**, med 334, min 98, 6.8x, bottom half 32%.
- Crates are about 50% of the game.

**4. Problems:**
- Overpaid by about 1.4x. Two causes:
  - The 8-team placement table drops the 45/30 tail.
  - Our Laboratory spawns many crates (`crates.per-type` plus stacks of 18).
- The freeze takeback is not nerfed but the freeze is: an ELO-nerfed team pays back 25 for a +23.75 credit (`TeamScoring.java:639-640` only boost/nerf positive credits).

**5. Verdict:**
- The values are MCC. Fix the **crate count** in the map config (or apply a per-game weight of about 0.75), not the coin values.
- Remove the dead `room` / `escape` keys.

## 11. Parkour Warrior (`parkourwarrior`; OURS per-challenge)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Parkour_Warrior):
- Stone medal 2.
- Bronze/silver/gold totals that rise with how many medals you hold (5..60 / 10..100 / 15..140).
- Team multiplier from endings: +0.15 / +0.35 / +0.8.

**2. Ours** (`plugins/McmParkourWarrior/config.yml`; `Settings.java:102-110`):
- Main 10 per challenge × (1 + 0.15 per stage), bonus 8/12/16, endings 25/50/80.
- Replica courses pay 10..20 per checkpoint and 80 to finish.
- x3 (MCC 1 pass), then x0.8 (12-11).

**3. Paid:**

| Event | Avg | Top/bottom | Bottom half's share |
|---|---|---|---|
| MCC 1 (old) | 80 | | |
| MCC 2 | 293 | 5.3x | 38% |
| MCC 3 | 300 | 3.7x | 39% |

- Not played since the x0.8 pass; projected about 240.

**4. Problems:** none structural. It is individual and the payout is fair (the most even bottom-half share). The team multiplier was dropped on purpose.

**5. Verdict:** **Ours is better for us** (simpler, the same at any player count). Keep it, and check after the next play.

## 12. Parkour Tag (`parkourtag`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Parkour_Tag), 9 rounds:
- Runners: 2 per 10 s, and a 60 pool shared by the team's runners if any survives.
- Hunter: tag 6, −1 per 10 s; tag all 42, −7 per 10 s.
- First clear: 120 shared.

**2. Ours:** exactly MCC (`ParkourTagGame.java:1618-1628`), plus bye 120 (OURS, odd team count only).

**3. Paid:** MCC 1 227, MCC 2 259. Not played since.

**4. Problems:** same as Battle Box. A round robin of 8 teams is 7 matchups (MCC2 shows 9 rounds, so check whether teams replay). The head-to-head boost sharing also applies.

**5. Verdict:** **Ours = MCC, keep.** If it runs fewer than 9 rounds, use the same 9/rounds scale as Battle Box.

## 13. Build Mart (`buildmart`)

**1. MCC** (https://mcchampionship.wiki.gg/wiki/Build_Mart):
- 20 per star (golden build = 7 stars).
- Partial credit by % complete.
- Employee of the Month 100/50/25 in 3 categories.

**2. Ours** (`BuildMartGame.java:164-171`): `per-star: 16` (owner 12-01 projection: "1.4x median"), with MCC partial credit and Employee of the Month.

**3. Paid:** only MCC 1, under the old rules (134 avg, 14 players absent). **No data for the current rule.**

**4. Problems:** the x0.8 trim is based on a projection, not on a played event.

**5. Verdict:** revert to **MCC 20** and judge after it is played.

## 14. Games not played in MCC 1-4

| Game | MCC rule | Ours | Verdict |
|---|---|---|---|
| Sky Blockle (MCC 1: 264 avg, 71x spread) | Kill 70, outlive 10, survive 150 (classic) | MCC defaults (`SkyBlockle/.../Settings.java:45-48`). The live config has no `coins:` section, so the old balance-pass values in COINS.md are no longer in effect. | Keep. Outlive 10 makes it the most N-sensitive game. |
| Grid Runners | Rooms 175 −17, course 500..55, paid at the end (https://mcchampionship.wiki.gg/wiki/Grid_Runners) | MCC values. OURS: paid immediately (`Mcc15Game.java:220-225`). | Keep. The 8-team table drops the low places (slightly rich). |
| Sands of Time | Keep what you escape with; Sphinx 20% fee (https://mcchampionship.wiki.gg/wiki/Sands_of_Time) | 1 coin per gold, banked coins split evenly (`SandsOfTimeGame.java:143-146`, `PyramidGame.java:291-293`) | Keep. |
| Dodgebolt | No coins, the winner takes the event (https://mcchampionship.wiki.gg/wiki/Dodgebolt) | All 0, winner wins the event (`DodgeboltGame.java:209-212`) | Keep. |
| Find the Button / Wizard Battle | not MCC | FTB 80 −4, minimum 20 (no cliff). Wizard Battle 70/10/150. | House games. Fine. |

---

## Cross-game summary (base coins per player, multiplier removed)

| Game | MCC rule | Ours now | Avg raw paid (MCC 1→4) | Verdict | Recommended change |
|---|---|---|---|---|---|
| TGTTOS | 40 −1, top-10 80..35, team 100..25; 6 rounds | Field ladder (N..1, new); top-10 and team x0.52; 9 rounds | 385 / 406 / 394 / **210** (cliff: about 7 per round got 0) | New finish rule better than MCC | Replace x0.6 with "× 6/rounds" on all per-round values |
| Race | (TGTTOS model) | Field ladder (new); x0.69 bonuses; 8 rounds | 392 / 135* / 331 / 280 | Inconsistent with TGTTOS | Same rule as TGTTOS (× 6/8) |
| Ace Race | 400 −10, placement 300..15, no checkpoints | MCC + OURS checkpoint/lap 10 | **454** (MCC 4) | Overpaid about 1.8x | 1st = 10 × racers; checkpoints 3-5 |
| Survival Games | 65/3/180, 650..330 | MCC ÷ rounds | 271 / 241 / 240 / 233 | = MCC, good | none |
| Battle Box | 15 / 160 / 60, 9 rounds | x1.1, 7 rounds | 254 / 215 / 206 / 219 | Structural underpay | MCC values × 9/rounds |
| Sky Battle | 40 / 2 / 50 / 65..5 | x1.25 | 215 / 222 | Fix widened the spread (160x) | MCC + outlive 2×39/(N−1) |
| Hole in the Wall | 2 / 2 / 100-70-30 | x1.4-1.5 | 219 / 172 / 179 / 269 | Now over-corrected | MCC + dynamic outlive; tune walls |
| Rocket Spleef | 3 / 10 / 150..65 | = MCC | 171 / 249 / 249 | Good (top-heavy by design) | none |
| Bingo | 50..5 by claim order, lines 200/100 | 45 flat (125/100%), lines 55/30 | 188 / 311 / 305 / 249 | MCC better (ours is flat, 2.7x) | Restore MCC shape |
| Meltdown 15 | 10 / 25 / 210..30 ×3 | = MCC + shatter; dead room/escape keys | **342** | Overpaid (crates, 8 teams) | Fewer crates or weight 0.75; delete dead keys |
| Parkour Warrior | Medals × team multiplier | OURS per challenge, x0.8 | 80 / 293 / 300 | Ours fine | none (re-check) |
| Parkour Tag | MCC | = MCC + bye | 227 / 259 | Good | × 9/rounds if fewer rounds |
| Build Mart | 20 per star, EotM | 16 per star | 134 (old rules) | Unproven nerf | Back to 20 |
| Sky Blockle / Grid Runners / Sands of Time / Dodgebolt | MCC | MCC | (not recent) | Good | none |

\* MCC 2 Race: only about 3 rounds paid placements.

## Global issues

1. **Magic nerf factors instead of rules.**
   - The factors are x0.867, x0.6, x0.8, x1.1, x1.25, x1.4-1.5, x0.75 and x16/20.
   - Each one hides a structural cause from section 0: rounds, outlive N², placement-table length, or round-robin length.
   - Replace them with three dynamic, documented rules:
     - (a) **Ladders scale to the field:** 1st = N × step.
     - (b) **Per-round values × MCC rounds / our rounds.**
     - (c) Optional: **outlive × 39/(N−1)**.
   - With all values back at MCC, configs can honestly say `[MCC]`.
2. **The event multiplier slot cannot balance a game.** The slot is positional (x1 … x3 by playlist order, `MinecraftMondayPlugin.java:4697-4721`), the same as MCC, so it cannot weight one game. If a game is still off after the rules above (Meltdown, Ace Race), add **one per-game weight** in the core (`coins.game-weight.<id>`, default 1.0) instead of editing per-action values.
3. **Short-team boost** (`TeamScoring.java:412-447`, applied at `:636-641`). x4/3 for a trio is the same as a "ghost member earning the team average", which is fair for team totals. Three side effects:
   - (a) **Head-to-head pairing gives the full opponent the boost too.**
   - (b) It follows *live* online count, so a disconnect boosts teammates mid-game.
   - (c) Manual `/mcm boost` overrides (MCC 4: Lime 1.3, Purple 1.33/1.85, Pink 2.0) touched most of four teams' coins.
   - Individual boards correctly use raw coins.
4. **ELO-cap nerf** (5-25%) multiplies every positive credit, team pools included, and stacks with the boost (MCC 4 Cyan: x1.33 × 0.95).
   - Negative credits (Meltdown unfreeze takeback) are not nerfed, so nerfed teams lose a little on every thaw.
   - Recorded MCC 4 Cyan −300, Orange −750 at factor 1.0.
5. **Rounding.** TGTTOS/Race team pools are rounded per share (`TgttosGame.java:1097`). The core keeps fractions, so the game should pass the exact pool.
6. **Documentation drift.** COINS.md no longer matches the live configs in several places:
   - It still lists TGTTOS "40 −1 / 80..35" and Race "40 −1".
   - It lists Ace Race checkpoint 0, but the live value is 10.
   - It lists Bingo 100/80/…, but the live value is 45 at 125/100%.
   - It lists the old Sky Blockle pass values.
   - Meltdown `room`/`escape` are dead keys.
7. **Spread is part of a game's identity.**
   - Race, Rocket Spleef, Sky Battle and TGTTOS are winner-take-most: the bottom half gets 17-27%.
   - SG, Bingo and Parkour Warrior are flat: 35-39%.
   - This is MCC-like and fine. But fixes should go on rules that reward everyone (walls, outlive, finishing), not on kills or top placements, or the bottom players drop further. Sky Battle x1.25 is the example: the bottom player got 4.

---

## Applied 2026-12-15

Owner: "every game that applies MCC coins should dynamically scale with the amount of players ... at every player count, 20-50,
the average coins per player without multipliers is roughly the same ... a system that makes the magic-number multipliers
unnecessary." Target **250 base coins per player per game, ±20%, at 20 / 30 / 40 / 50 players**. The rules are in `COINS.md`
"Scaling (2026-12-15)"; check with `python tools/mcc_coins/simulate.py`; spread per game in `COIN_DISTRIBUTION_2026-12-15.md`.

| Game | Change (config `coins:` unless noted) | Simulated avg N=20/30/40/50 |
|---|---|---|
| TGTTOS | Back to MCC values (40 −1, top-10 80..35, team 100/75/50/25) with `rounds-reference: 6` (x 6/9), `field-reference: 40` (ladder and top-10 stretched over the field; replaces this morning's "1st = number of racers", whose average grew with N), `teams-reference: 10` (team bonus stretched). x0.6 removed. Code: `Settings.java` (`placementPoints`, `top10Bonus`, `teamBonusPlaces/Pool`, `stretched`), `TgttosGame.java`. | 256 / 260 / 244 / 254 |
| Race | Exactly the TGTTOS system and values (x 6/8). x0.8 removed. Code: `Race/.../Settings.java`, `RaceGame.java`. | 254 / 258 / 242 / 253 |
| Ace Race | `field-reference: 40`: 400 −10 ladder and the top-19 placement stretched over the field. Checkpoint 10 → 2, lap 10 → 5. Dolphin's Grace and the checkpoint / elytra / trident code untouched (only `scoring.setField(...)` added at race start). Code: `RaceScoring.java`, `WorldRace.java`, `RaceGame.java`. | 279 / 272 / 267 / 271 |
| Survival Games | `field-reference: 40` (outlive x 39/(N−1)), `teams-reference: 10` (placement stretched, crate pool x teams/10). Code: `SurvivalGamesGame.java`. | 253 / 255 / 251 / 255 |
| Battle Box | MCC 15 / 160 / 60 (+ bye 80) with `rounds-reference: 9` (x 9 / rounds). x1.1 removed. Pools paid per member who played (unchanged), no automatic short-team boost in head-to-head games (core). Code: `BattleBoxGame.java`. | 245 / 247 / 262 / 248 |
| Sky Battle | MCC 40 / 2 / 50 / 65..5 with `field-reference: 40` (outlive x 39/(N−1)) and `teams-reference: 10`. x1.25 removed. Code: `Settings.java`, `MccSkyBattleGame.java`. | 228 / 227 / 225 / 226 |
| Hole in the Wall | MCC outlive 2 (x 39/(N−1)) and placement 100/70/30; wall **3** (MCC 2; the one lever left, it rewards every survivor). x1.4-1.5 removed. Code: `HoleInTheWallGame.java` (outlive now paid with `addCoins`, fractions kept). | 270 / 258 / 252 / 248 |
| Rocket Spleef | `field-reference: 40` (outlive x 39/(N−1), top-10 placement stretched to the top quarter). Code: `RocketConfig.java`, `RocketSpleefGame.java`. | 273 / 278 / 270 / 276 |
| Bingo | Claim-order decay 100 / 87.5 / 75 / 62.5 / 50% (floor 50%), square 68 (was 45 at 125/100%); lines unchanged 55/30. `bingo-placement-percent` now accepts fractions. Code: `Settings.java`, `BingoGame.java`. | 273 / 244 / 233 / 220 |
| Meltdown | `mcc15.coins`: `teams-reference: 10` (placement stretched, crate pool x teams/10) and `game-weight: 0.8` on every award. Dead `room` / `escape` keys deleted. Code: `Md15Game.java`, `Md15Crates.java`, `Md15Combat.java`, `Md15Mobs.java`. | 238 / 238 / 233 / 236 |
| Parkour Warrior, Parkour Tag | No change: per-challenge coins / always 9 rounds with per-member pools, so they do not depend on the player count (~237 / ~243). | |
| Build Mart | No change (owner). | |
| Core `TeamScoring` | Head-to-head games (any pairing active): **no automatic short-team factor** for anyone (was: both sides got the larger factor). Manual `/mcm boost` unchanged. The 12-15 ELO-nerf-on-negatives line is kept. Comments updated in `MinecraftMondayPlugin.java` and `McmGameContext.java`. **Core not rebuilt.** | |

Not changed: Sky Blockle (outlive 10, the most N-sensitive game; not simulated), Grid Runners (owner: redo later), Sands of
Time, Find the Button, Dodgebolt. Audit global issue 5 (TGTTOS/Race team pools rounded per share) is unchanged: shares are still
rounded to whole coins per member.
