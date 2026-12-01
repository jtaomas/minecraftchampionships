# Our coin scoring vs MCC official (read-only audit, 2026-12-01)

MCC reference: `game-plugins/research/mcc_official_scoring_2026-12-01.md`.
Ours: live `plugins/<Plugin>/config.yml` (wins over jar defaults) plus the game source in `game-plugins/<Game>/src/main/java`.
`game-plugins/COINS.md` is partly STALE: its per-game tables still list some MCC values that the live configs have since changed (Ace Race, Bingo, SG, Rocket Spleef, Parkour Tag, PW). Numbers below are from the live configs.

All totals are "base x1.0 coins per player" for a winning/top team in 10 teams x 4 players, before the event multiplier. They are estimates; assumptions are stated per game. "Pool" = team pool, each member gets pool / 4.

## Core rules (apply to every game)

| Rule | MCC | Ours | Verdict |
|---|---|---|---|
| Event multiplier by game slot | x1.0, 1.5, 1.5, 2.0, 2.0, 2.5, 2.5, 3.0 (8 games) | Same list, `plugins/MinecraftMondayCore/config.yml:80-100`; 6-game list also present; Dodgebolt/Decision Dome skipped as slots | Same |
| Multiplier applies to every coin | yes | yes, `MinecraftMondayPlugin.pay()` multiplies everything (`:4820`) | Same |
| Team pool split | "shared amongst the team" = pool / 4 each | `ctx.teamShare` = pool / `coins.mcc-team-size` (4) per online member (`:4866`), config line 71-72 | Same when team size is 4 |
| Short-team bonus | none that we know of | Every personal coin is multiplied by teams.size / online team size (`TeamScoring.teamCoinFactor` :309-323); pools also scaled (`addTeamCoins` :4859-4863). A trio gets x1.33, a duo x2 | OURS, structural difference. Helps short teams; does not exist in MCC. Turn off (`coins.short-team-bonus: false`) for exact replication |
| LIVE core config right now | 10 teams x 4 | `teams.size: 2`, `teams.count: 8` (core config.yml ~line 68-70) | Test setup. With size 2 and `mcc-team-size: 4`, every team pool pays HALF the MCC amount (a duo gets 2 x pool/4 and the short-team factor is 1). Set size 4, count 10 for real events |
| Personal vs shared | mix | Same split as MCC in every game, except where noted | |

---

## Battle Box
- MCC: 15 per elimination; round win 160 shared; draw 60 shared to both.
- Ours (`plugins/McmBattleBox/config.yml:25-29`): elimination 16, round-win 180 pool, draw 60 pool, bye 90 pool (MCC has none; with 10 teams there are no byes). 9 rounds max (`max-rounds: 9`, code `BattleBoxGame.java:158,442`). Pools via `awardTeam` -> `teamShare`, personal kills via `addKillCoins` (`:1133`).
- Differences: +1 per kill (+7%), +20 per win (+12.5%) = the balance pass 2 "256 per player" target. Bye is OURS and only matters with an odd team count.
- Player-count dependence: bye appears only with odd teams; pool share depends on online members.
- Estimate (top team wins 8 of 9, ~9 kills each): ours 8x180/4 + 9x16 = 360 + 144 = ~504; MCC 8x160/4 + 9x15 = 320 + 135 = ~455. A middling team (4 wins): ours ~290, MCC ~260.
- Verdict: slightly better/higher than MCC (+10%); same structure, nothing unfair. Easy to revert to 160/15.

## Meltdown (`meltdown15`, Laboratory + facility)
- MCC: crate 10 shared; freeze 25 (taken back on thaw); per-round team placement 210...30 shared; 3 rounds.
- Ours (`plugins/McmMeltdown/config.yml`, `mcc15.coins` ~96-102; code `Md15Game.java:94-95,341-345`, `Md15Crates.java:311`, `Md15Combat.java:117,183,383`): crate 10 pool, freeze 25 to shooter and taken back when thawed, placement [210,190,170,150,125,100,80,60,45,30] paid every round, `rounds = 3`. Identical constants.
- Differences: (a) teams alive when a round ends tie for 1st and split the sum of their places (`McmCoins.tiedShare`, `Md15Game.java:702`); teams wiped at the same instant also split. MCC ranks by survival time, so a tie-break by who died last is lost. (b) `room: 10`, `escape: 30`, `shatter: 3` exist in config but the live Md15 code reads only crate, freeze, shatter, placement; room/escape are dead keys, and shatter only pays with mobs on (mobs are off). (c) Solo testing pays no placement.
- Player-count dependence: placement table is 10 long; with 8 teams the last two values are never used (the scale bottoms out at 60 for 8th instead of 30 for 10th). Pool / 4 per online member.
- Estimate (top team, 3 rounds): placement 210/4 x 3 = ~158; crates ~8 per round x 2.5 x 3 = ~60; freezes ~2/player/round x 25 x 3 = 150 => ~370. Ours = MCC.
- Verdict: same.

## Sky Battle (`mccskybattle`)
- MCC: 2 per other death while alive; 40 per elimination; 50 split among survivors; team placement 65...5 shared; 3 rounds.
- Ours (`plugins/McmSkyBattleMcc/config.yml:13-17`; `MccSkyBattleGame.java:689-691,778-786`): kill 40, survive-death 2, alive-at-end 50 split among surviving members of the winning team, team-bonus [65,55,46,37,29,22,16,12,8,5] via `addTeamCoins`, rounds 3. Identical.
- Differences: placement is paid when the round ends from the final ranking (not at the moment a team's last player dies); same numbers, ties share a place. The 50 pot goes only to survivors of the winner (same in MCC).
- Estimate (top team): per round ~16 placement + ~25 alive share + ~60 kills + ~40 survive-death = ~140; x3 = ~420. Ours = MCC.
- Verdict: same.

## Survival Games (`hungergames`)
- MCC: airdrop crate 180 shared; 3 per other death while alive; 65 per elimination; team placement 650...330 shared.
- Ours (`plugins/McmSurvivalGames/config.yml:37-43`; `SurvivalGamesGame.java:1673-1680,1694-1708,1790-1801,1489`): kill 150, outlive 2, airdrop 300, placement [250,230,215,200,185,175,160,150,140,130]. `rounds: 2` and `scale-for-multi-round: true` halves kill, outlive and placement per round: kill 75, outlive 1, placement 125,115,108,100,93,88,80,75,70,65 per round. The airdrop is NOT halved (300 pool each, 4 crates per round: `timings.crate-count: 4`).
- Differences: per round, kill 75 vs 65 (+15%); outlive 1 vs 3 (-67%); crate 300 vs 180 (+67%, and 4 per round); placement per round 125..65 vs MCC 650..330 (about 5x smaller) so MCC's biggest SG payout (placement) is almost gone. Plays 2 rounds where the official file lists no round count (assumed 1).
- Player-count dependence: `scaleCoins` divides by number of rounds, not players. Placement table length 10.
- Estimate (top player per round): ours kills 3x75=225 + crate share ~75 (300/4 for one crate) + placement 31 + outlive ~30 = ~360; two rounds ~720. MCC (1 round): placement 162 + kills 4x65=260 + outlive ~90 + crate 45 = ~560. A weak team: ours ~60-100 per round; MCC ~100 (placement 82 + a few outlive).
- Verdict: different shape. Ours pays fighting and crates, MCC pays surviving to the end. Total per game ours ~1.3x MCC if MCC is one round. A crate (300) is worth 4 kills, so crate-camping is proportionally stronger than MCC. Worse fidelity; fair in itself.

## Ace Race
- MCC: finish 1st 400, minus 10 per later finisher; placement bonus 300/240/180/120x6/60x5/15x5; nothing if you DNF; 3 laps.
- Ours (`plugins/McmAceRace/config.yml:11-17`, `RaceScoring.java`): finish-first 150, step 4 (never below 0), placement [100,80,60,40x6,20x5,10x5], plus 20 per checkpoint crossed (every lap) and 40 per lap completed except the last (`RaceScoring.java:32-38`). Personal coins. Clouds 2 = 2 laps x 2 checkpoints per lap (config comment `:16`).
- Differences: top prizes 250 vs 700; slope per place 4 vs 10; DNFs still earn checkpoint and lap coins (MCC pays nothing); with 40 racers finish coins hit 0 from about the 39th finisher (MCC bottoms at 10).
- Estimate: winner ours 150+100+80 (4 checkpoints)+40 = ~370 vs MCC 700; 20th place ours 74+0+120 = ~194 vs MCC 210; 40th ours ~120 (checkpoints only) vs MCC 10. Average per player ours ~208, MCC ~250 (40 finishers).
- Verdict: ours flatter and more forgiving, rewards progress. Fair to weak racers, but the winner is paid only about half of MCC and rewards the right thing less. (Per owner memory, Clouds 2 is the bar for map quality, not scoring.) Clear departure from MCC, scale is OK.

## Hole in the Wall
- MCC: 2 per fall while you stand; 2 per wall survived; placement 100/70/30 (split on ties); round ends at once if one team is left; 3 rounds.
- Ours (`plugins/McmHoleInTheWall/config.yml:57-60`, `HoleInTheWallGame.java:266-269,398-400,837,1004-1014`): outlive 2, WALL 3, placement [100,70,30], ties split the sum; `rounds: 3`. Round length 270 s main + 60 s overdrive; wall interval ramps 6 s to 2 s (`interval-by-level`).
- Differences: wall 3 vs 2 (+50%, and walls come faster than MCC's). I found no "round ends at once if one team is left" rule in the code (players are individuals, not teams, in the sweep).
- Estimate (round winner): 100 + 2x39 outlive + ~60 walls x 3 = ~360; MCC ~100 + 78 + ~30 walls x 2 = ~240 (wall count assumed). Per game top player: ours ~900, MCC ~600. Mid players ours ~250, MCC ~170.
- Verdict: ours pays more (walls are the bulk); closer to MCC if wall is set back to 2. Long surviving is rewarded more than the finish ranking (placement stays the same small 100). Slightly worse for balance (HITW becomes one of the biggest games).

## Parkour Tag
- MCC: runner 2 per 10 s survived; whole round survived 60 shared among runners; hunter tag 6 minus 1 per 10 s; tag-all 42 minus 7 per 10 s; first team to tag all 120 shared.
- Ours (`plugins/McmParkourTag/config.yml:6-15`; `ParkourTagGame.java:68,1131,1188,1309-1333,1565-1574`): survive 2 per 10 s; runners-survive pool 66 over 3 runners (22 each); tag 7 (-1 per 10 s, min 1); tag-all 46 (-7 per 10 s); first-clear pool 132 (33 each); bye pool 132. Hunts are 45 s (not 60), round-robin schedule.
- Differences: all bonuses +10% (rebalance); shorter hunt means 4-5 survival ticks instead of ~6; the "bye" (odd team count) pays 132 pool, MCC never has byes. `splitPoints` removes the short-team factor so pools are not paid twice (good).
- Estimate (top team per game): ~9 rounds x ~30 = ~270; MCC ~250. Equal.
- Verdict: same, slightly higher (+10%).

## Parkour Warrior (normal)
- MCC: stone medal 2 each; bonus bronze/silver/gold medals (5,15,25,40,60 / 10,25,45,70,100 / 15,30,55,90,140 totals); team multiplier from endings (+0.15 / +0.35 / +0.8).
- Ours (`plugins/McmParkourWarrior/config.yml:60-83`): no medals, no multiplier. main 12 per main checkpoint x (1+0.15 per stage above 1); bonus bronze 10 / silver 15 / gold 20 (same stage scale); ending bonus easy 30 / medium 60 / hard 100; the replica course `mcc6_full`/`mcc10_full`: 23 checkpoints [12x3, 15x6, 19x6, 22x3, 25x5] = 431 plus finish 100 (`Scoring.java`, `ParkourWarriorGame.java:676-699`). Skips (after 8 falls or 90 s) pay nothing. `time-seconds: 720`.
- Differences: structure completely different (flat per-checkpoint pay instead of medals x multiplier). The replica maps pay a max of ~531; the branch maps ~75 x scale + bonus + ending, up to roughly 450 per COINS.md.
- Estimate: full run ours ~531 (replica) / ~450 (branch); MCC top teams end ~300-400 with a hard ending; typical ours 150-300, MCC ~100-250.
- Verdict: different system, similar order of magnitude; ours more generous for linear completion. Not MCC-faithful (owner decided so).
- PW Survivor: does NOT exist. Only mentioned in source comments (`map/Mechanics.java:14,19`) and COINS.md "not built". Nothing to compare.

## Rocket Spleef
- MCC (Rush): 3 per player out-survived; 10 per elimination (last hit); placement 150,125,110,100,90,85,80,75,70,65 (survivors by height).
- Ours is the OLD Rocket Spleef (`plugins/McmRocketSpleef/config.yml:62-68`, `RocketConfig.java:91-95`, `RocketSpleefGame.java:736-769`): outlive 3.8, elimination 20, `sole-team-survival` 250 to each player alive at round end if all survivors are one team (a lone winner always qualifies), second-place 100, third-place 50 (rounds with 6+ players), 3 rounds.
- Differences: outlive +27%; elimination 2x; no placement ladder for the pack (MCC pays all ten places 150..65, ours pays only top 3 plus the 250); the flat 250 is paid to every survivor of a team (up to 4 players) while MCC's 150 is a placement.
- Estimate (per round, top player): ours 3.8x39 = 148 + elims ~2x20 = 40 + 250 = ~440, per 3 rounds ~1000-1300 if dominant; typical top team member ~500 per game. MCC: 150 + 117 + 20 = ~290 per round. Mid-pack player: ours ~3.8x20 = 76/round, MCC 3x20 + 90 = 150/round.
- Player-count dependence: 2nd/3rd bonuses only when round started with 6+ players; outlive scales with lobby size.
- Verdict: ours is winner-takes-most and clearly higher at the top (potentially the largest per-player payout of any game); mid-pack gets less than MCC. Worse on balance and fidelity; the biggest "winner dominates" risk.

## TGTTOS
- MCC: finish 1st 40, 1 less per place; per-map placement 80,75,...35; first 4 teams all finished 100/75/50/25 shared; 6 rounds.
- Ours (`plugins/McmTgttos/config.yml:88-100`): finish-first 29, step 1; top10-bonus [46,43,41,37,34,32,29,26,23,20] (x0.575 of MCC, "coin audit"); team-bonus [100,75,50,25] same; checkpoint 2 each (cap 10, OURS); line-bonus 5 medium / 15 hard per gate group, cap 75 (OURS, maps with gates); `rounds: 9`.
- Differences: top rewards are smaller per round (winner 29+46 = 75 vs MCC 40+80 = 120) but there are 9 rounds instead of 6; checkpoints and line bonus pay slower racers too. Finisher count scales (finish 1 less per place).
- Estimate (per round, winner team member): ours 29+46+10 + team 25 = ~110 (+up to 75 line bonus on gate maps); MCC 40+80+25 = 145. Per game (average of a good team, ~5th per round): ours ~84 x 9 = ~750; MCC ~110 x 6 = ~660. Weak team: ours ~20 x 9 = 180 (checkpoints), MCC ~25 x 6 = 150.
- Verdict: similar totals, flatter per round (checkpoint pay lifts the bottom). Slightly different shape; fine.

## Build Mart
- MCC: 20 per star (normal 1-5, Golden 7); partial credit by completion at end; Employee of the Month 100/50/25 to the top 3 teams in each of 3 categories.
- Ours (`plugins/McmBuildMart/config.yml:11-27`, `BuildMartGame.java:155,818-870,903-907`): 15 per star to EACH player, same for every team/order; gold = 7 x 15 = 105; unfinished builds pay 0.8 x value x fraction of right blocks at game end; `game-seconds: 720`. No Employee of the Month. The old 50/decay keys are inert while `per-star` > 0.
- Differences: 15 vs 20 per star (-25%); gold 105 vs 140; no EotM bonuses (up to 3 x 100 per team); partial credit factor 0.8 (MCC full %).
- Estimate (top team, ~25 stars): ours ~375 + partial ~30 = ~405 per player; MCC ~500 + EotM (a top team often wins 1-2 categories: +25-50 each member) = ~540. Typical team (12 stars): ours ~190; MCC ~245.
- Verdict: ours worse on fidelity (-25%, no EotM), but scale-balanced to the other games; EotM is a missing mechanic.

## Bingo but Fast
- MCC: per square 50/40/30/20/10 then 5 for 6th-10th team (same for every square); lines (12): first 4 lines 200 each, the rest 100; shared.
- Ours (`plugins/McmBingo/config.yml:18-33`): `bingo-tier` [65,85,115,140] by square difficulty (easy..very hard); `bingo-placement-percent` [100,90,80,70,60] (floor 60%, so 6th-10th also get 60%); lines first 4 = 120, later = 50, max 6 lines paid; full card 0, pvp 0. Pools / 4 per member.
- Differences: harder squares pay up to 2.8x MCC's 50; late claimers still get 60% of the tier instead of 10-5%; lines pay 60% / 50% of MCC and stop at 6 (MCC pays up to 12).
- Estimate (10 min): top team 20 squares at avg tier ~90 x ~0.85 = ~1540 + lines 4x120+2x50 = 580 => ~2120 pool = ~530 per player; MCC 20 x ~40 = ~800 + lines (4x200+2x100) = 1000 => ~1800 pool = ~450. Normal team 12 squares: ours ~720 + ~1 line 120 = ~840 pool = ~210; MCC ~12x20 = 240 + ~1 line 200 = ~440 pool = ~110.
- Verdict: different. Ours is ~1.9x MCC for ordinary teams and ~1.2x for top teams, so it flattens the field (speed matters less, finishing squares at all matters most). Worse on fidelity (MCC's decay by claim order is the game's race element), but still within per-event scale.

## Grid Runners (`gridrunnersmcc` = Mr*, `gridrunners15` = Mcc15*)
- MCC: per-room placement 175 (-17 per place) shared, nothing for unfinished rooms; course placement 500,400,...55; paid at end.
- Ours (`plugins/McmGridRunners/config.yml:6-15`; `GrCoins`, `MrGame.java:146-152,535,620-630`, `Mcc15Game.java:216-221,993-1124`): room-first 175, step 17, course placement same table, rank by room duration, pay-timing `immediate`: each room pool is paid the moment the team clears it, the course pool at the finish line (`pay-timing: end` = MCC). Personal coins in gridrunners15 are off (`mcc15.coins.personal: false`).
- Differences: only timing. A subtle issue: with immediate pay the room place is provisional (rank among teams that have cleared so far, `Mcc15Game.java:984-994`; `MrGame.payAll()` at the end only pays rooms not already paid). A team that clears later but with a shorter in-room time can also be paid 1st, so two teams can get 175 for the same room (small overpay). MCC computes final places first.
- Estimate (8 rooms + course): top team 8 x ~158 avg + 500 = ~1760 pool = ~440 per player; 5th team ~850 + 200 = ~1050 pool = ~260. MCC the same.
- Verdict: same numbers; small ordering/overpay quirk from paying immediately.

## Railroad Rush
- MCC: 2 per block; track-length placement 650...150; checkpoint 100; emerald 25; all shared.
- Ours: source exists (`game-plugins/RailroadRush`, `config.yml:5-10`: per-block 2, placement [650,525,475,425,350,300,250,200,175,150], checkpoint 100, emerald 25; `RailroadRushGame.java:98,648,923-926,1153`) and a built jar is in `game-plugins/RailroadRush/target/McmRailroadRush.jar`, but there is NO `McmRailroadRush.jar` or config in `plugins/` and no `_built` copy: not deployed on the live server. If deployed, identical to MCC.
- Estimate: COINS.md projects ~440 normal / ~700 top per player.
- Verdict: same (when installed). Second-largest top total of the set.

## Sands of Time (`sandsoftime15` Pyramid; `sandsoftime` classic)
- MCC: you keep the coins you collect and escape with; the Sphinx banks coins from inside with a 20% tax.
- Ours (`plugins/McmSandsOfTime/config.yml:4-9,14-37`; `COINS.md`): 1 coin per gold coin; pyramid stack values [30,5,20,30], chests 50/100/200/400, mob kill 3, sacrifice 25 (OURS, "a few coins"), Sphinx fee 20%, death keeps 80% in a grave, locked-in loses carried coins. At game end the team bank is paid once with `addTeamCoins` (pool / 4 per member, +short-team factor); `split-banked-evenly: true`. Each team plays its own run copy.
- Differences: our end-of-game coins are a shared team bank split evenly (official MCC text says you keep what you personally escape with); sacrifice coins are our own number. Full clear of one copy = 2,445 base.
- Estimate (4 players): a full clear = ~2445 pool = ~611 per player; MCC best runs about 1,100 per COINS.md note; typical team ~1200-1800 pool = 300-450 per player.
- Verdict: close in scale; shared split differs from personal pay (MCC 8 history says banked coins are split, so likely matches; the official page does not say). Same-ish.

## Dodgebolt
- MCC: no coins, winner takes the event.
- Ours (`plugins/McmDodgebolt/config.yml:22-26`): all coin keys 0, `winner-wins-event: true`.
- Verdict: same.

---

## Totals at a glance (base coins per player, winning/top team, 10x4 assumed)

| Game | MCC est. | Ours est. | Ratio |
|---|---|---|---|
| Battle Box | ~455 | ~504 | 1.1x |
| Meltdown (3 rounds) | ~370 | ~370 | 1.0x |
| Sky Battle (3 rounds) | ~420 | ~420 | 1.0x |
| Survival Games | ~560 (1 round) | ~720 (2 rounds) | ~1.3x |
| Ace Race (winner / average) | 700 / 250 | 370 / 208 | 0.5x / 0.8x |
| Hole in the Wall | ~600 | ~900 | ~1.5x |
| Parkour Tag | ~250 | ~270 | 1.1x |
| Parkour Warrior | ~300-400 | ~450-530 (full run) | ~1.3x |
| Rocket Spleef | ~600-900 (3 rounds, assumed) | ~1000-1300 | ~1.5x |
| TGTTOS | ~660 | ~750 (9 rounds) | 1.1x |
| Build Mart | ~540 | ~405 | 0.75x |
| Bingo | ~450 | ~530 | 1.2x (1.9x for normal teams) |
| Grid Runners | ~440 | ~440 | 1.0x |
| Railroad Rush (not installed) | ~700 | ~700 | 1.0x |
| Sands of Time | ~600-1100 | ~600 (full clear) | ~1.0x |

## Overall summary

- Identical to MCC: Meltdown, Sky Battle, Grid Runners (timing only), Railroad Rush (not deployed), Dodgebolt, Sands of Time (roughly), the event multiplier list, and pool / 4 splitting.
- Close: Battle Box (+7-12%), Parkour Tag (+10%), TGTTOS (smaller top prizes but 9 rounds vs 6, checkpoint and line extras).
- Most off: Survival Games (placement ~5x smaller, crate 1.67x, 2 rounds, outlive 1 instead of 3), Ace Race (finish/placement ~0.5x and extra checkpoint/lap pay), Bingo (tier pricing, 60% floor, lines 120/50 capped at 6), Rocket Spleef (old game, 250 flat survival bonus, kills 2x, no placement ladder), Hole in the Wall (wall 3 vs 2), Parkour Warrior (own system), Build Mart (15 vs 20 per star, no Employee of the Month).
- Would dominate an event: Rocket Spleef (a lone winner takes 250 + ~150 outlive + kills each round, up to ~440 a round), Hole in the Wall (about 900 for a top player) and Bingo for ordinary teams. Railroad Rush (not installed) and Battle Box also carry high totals in MCC itself.
- Structural differences: (1) short-team bonus (x1.33 trio, x2 duo) exists only in ours; (2) live core is size 2 / count 8, so team pools pay half until it is set to 4 / 10; (3) multiplier is per game slot, same as MCC; (4) 9 rounds of TGTTOS and 2 of SG vs MCC's 6 and (assumed) 1; (5) our team placement tie handling splits the sum of tied places (MCC ranks by survival time in Meltdown); (6) our SG scaling halves per-round values by `roundMaps.size()`, so changing the map list changes payouts; (7) unused/dead keys: Meltdown `room`/`escape`, Build Mart per-build/decay while `per-star` > 0, Rocket Spleef old keys; (8) COINS.md is stale in several tables and should be refreshed from the live configs.
- Not in MCC list but live: Race (TGTTOS values), Sky Blockle, Wizard Battle, Find the Button (house games).
