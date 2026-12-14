# Block Showdown coins (MCC rules)

Every game pays **MCC coins**. A player earns exactly what they would earn in MCC. There is no more
"points = coins ÷ 5" anywhere.

- Games award the **base** MCC value (the x1.0 numbers below).
- The core multiplies every award by the **event multiplier** of the game slot.
- Fractions are kept exactly. For example, 3 coins at x1.5 is 4.5, and two of them credit 9.
- Chat shows the multiplied amount: `+22.5 coins (reason)`.
- The sidebar shows `Game Coins: (x2.5)`.

Sources (fetched 25 Nov 2026):

- **W:** the community MCC wiki, `https://mcchampionship.fandom.com/wiki/<Game>`, section "Coin Rewards" plus its History table.
- **R:** the official rules pages, `https://mcchampionship.com/pages/<game>`. They block automated fetches, so they were checked only through search summaries: Ace Race 400/-10 and placement bonus, Battle Box 15/160/60, Survival Games airdrop 180, Railroad Rush 2 per block and checkpoint 100, Parkour Warrior Survivor final survivor 100, Rocket Spleef Rush 1st 150.
- **A:** our archive, `game-plugins/research/mcc_archive/<game>/*/notes.md`.
- `mcc.wiki.gg` refused access (401/403).

**OURS** marks a value MCC never had. These are house rules in MCC style, and you can change them in `config.yml`.

## Event rules (core, `plugins/MinecraftMondayCore/config.yml` → `coins.*`)

| Rule | Value | Source |
|---|---|---|
| Event multiplier, 8-game event | game 1 x1.0, games 2-3 x1.5, games 4-5 x2.0, games 6-7 x2.5, game 8 x3.0 (`coins.event-multiplier.eight-games`) | W [Coin](https://mcchampionship.fandom.com/wiki/Coin) "Coin Multiplier"; A parkour_tag/pt-2 (x1.0 / x2.5 / x3.0 seen) |
| Event multiplier, 6-game event | x1.0, x1.5, x2.0, x2.0, x2.5, x3.0 (`six-games`) | W Coin |
| Other playlist lengths | OURS: mapped proportionally onto the 8-game list. The first game is always x1.0 and the last game x3.0. | OURS |
| Games that do not count as a slot | `dodgebolt`, `decisiondome` (`no-coin-games`); they always pay x1.0 | W Dodgebolt ("no coins") |
| Single game outside a championship (`/mcm play`) | x1.0 (`outside-championship`; staging can set e.g. 2.5) | OURS |
| On/off | `coins.event-multiplier.enabled: true` (on by default, as in MCC) | |
| Team totals | A team's total is the sum of its members' coins. The highest team total after the coin games reaches the final. | W MC_Championship |
| Team pools ("X coins shared amongst the team") | Each online member gets **pool ÷ 4**, the MCC per-member share (`coins.mcc-team-size: 4`). With `coins.team-pool-split: team`, the pool is split across our actual members instead. | W (e.g. Battle Box "160 (40 for each member)") |
| Dodgebolt | No coins. In a championship, **the Dodgebolt winner is the event champion** (`ctx.setEventWinner`), whatever the coin totals. The winner also takes the top podium spot. | W [Dodgebolt](https://mcchampionship.fandom.com/wiki/Dodgebolt) |
| Decision Dome | No coins. It only picks the next game; power-ups change eggs, not coins. | W Decision_Dome |
| Built-in Minecraft Monday events (sg, parkour, dropper, tntrun, spleef, kitpvp, survival, oneshot) | Unchanged. These are not MCC games and have no multiplier. | |

API (core 3.3 additions, all default methods so older games still load):

- `ctx.addCoins(uuid, coins, reason)`: give coins to one player.
- `ctx.addTeamCoins(sideKey, pool, reason)`: give an MCC team pool to a side.
- `ctx.teamShare(pool, members)`: the per-member share of a pool.
- `ctx.coinMultiplier()`: the current event multiplier.
- `ctx.setEventWinner(sideKey)`: name the event champion.
- `McmCoins`: pure helper functions.

`addPoints` and `addSidePoints` are multiplied the same way. A negative `addPoints` takes coins back, for example when a round is skipped.

## Per game (base x1.0 coins)

### Ace Race (`acerace`): **[MCC]** official values (2026-12-01; was OURS 150/-4, placement 100..10, checkpoint 20, lap 40)
| Action | Coins | Source |
|---|---|---|
| Finish all laps | 1st finisher 400, then 10 less for each later finisher (never below 0) | R |
| Placement bonus | 1st 300, 2nd 240, 3rd 180, 4th-9th 120, 10th-14th 60, 15th-19th 15 | R |
| Checkpoint, lap, not finishing | 0 (`coins.checkpoint: 0`, `coins.lap: 0`) | R ("nothing if you don't finish") |

### Battle Box (`battlebox`): current, **[MCC]** values (2026-12-01; was 16 / 180 / 60 / bye 90)
| Action | Coins | Source |
|---|---|---|
| Personal elimination | 15 | W [Battle_Box](https://mcchampionship.fandom.com/wiki/Battle_Box); R; A bb-2, bb-3 |
| Round win (capture, or most centre blocks at time-out) | 160 team pool (40 each) | W; R |
| Draw | 60 team pool to both teams (15 each). The MCC 21 remix paid 80. | W; R |
| Bye round | **OURS** 80 team pool = half a round win (the expected win of an even match). Only with an odd team count; MCC has 10 teams in a round robin, so it never has byes. | OURS |

### Bingo (`bingo`, Bingo but Fast): **[MCC]** scoring shape, **owner-balanced values** (2026-12-01; was OURS tiers 65/85/115/140, 100..60%, lines 120/50 capped at 6)

**Owner balance 2026-12-01:** at MCC's values Bingo paid about 140 base coins per player against a median game of about 241 (0.58x; MCC 1 re-score). Squares are doubled (50 -> 100) and lines are x1.25 (200/100 -> 250/125), which brings it to about 241. Placement percentages are MCC's.
| Action | Coins | Source |
|---|---|---|
| Square obtained | Team pool by how many teams got it before: 1st 100, 2nd 80, 3rd 60, 4th 40, 5th 20, 6th-10th 10 (MCC: 50/40/30/20/10/5). The same for every square, whatever its difficulty (`bingo-tier: [100, 100, 100, 100]`, `bingo-placement-percent: [100, 80, 60, 40, 20, 10]`). | W [Bingo_but_Fast](https://mcchampionship.fandom.com/wiki/Bingo_but_Fast); R |
| Line (row, column, diagonal) | First 4 lines of a team: 250 each; the rest: 125 each, all 12 paid (team pools; MCC 200/100) | W; R; owner balance |
| Full card | **OURS** 0 (off) | OURS |
| PvP kill | **OURS** 0 (off) | OURS |
| Lockout Bingo (`lockout`, disabled) | **OURS**: claim 100, line 200. MCC 7-P23 lockout paid 45/30/20/10/5 per person for the 1st-5th team. | W "Past Scorings" |

### Build Mart (`buildmart`): old Build Mart (MCC 3-13) with the P25 Blueprint Gallery and Gold Builds; **[MCC]** coins, per-star **owner-balanced** (2026-12-01)

**Owner balance 2026-12-01:** at MCC's 20 per star Build Mart paid about 337 base coins per player against a median game of about 241 (1.40x; MCC 1 re-score). `per-star` is 16, which brings it to about 275 (1.14x); partial credit scales with it. Employee of the Month stays MCC's.
| Action | Coins | Source |
|---|---|---|
| Complete a build | stars x `coins.per-star` (**16**; MCC 20, was 15) **to each player**, the same for every team and order (no decay). `per-star: 0` = the old MCC 3-13 rule: 30 minus 2 for every earlier completion | R |
| Complete a Golden Build | 7 stars x 16 = **112** (MCC 140, was 105) | R |
| Game end | Each player gets the **full** % of right blocks of each unfinished build x its value (`partial-share: 1.0`, was 0.8). Gold builds are excluded. | R; W History (MCC BG) |
| Employee of the Month (game end) | **New:** the top 3 teams in each category get 100 / 50 / 25 team pools: most stars (Entrepreneur), most builds (Line Cook), highest average stars per completed build (Quality Assurance). Only teams with a completed build rank; tied teams split the sum of their places. `coins.employee-of-the-month` | R |
| Gallery, gold timing | No coin effect of their own | A bm-3 (BUILDS.md) |

### Dodgebolt (`dodgebolt`)
| Action | Coins | Source |
|---|---|---|
| Everything | 0. The winner wins the event. | W [Dodgebolt](https://mcchampionship.fandom.com/wiki/Dodgebolt); A dodgebolt/db-1 |

### Find the Button (`findthebutton`): **OURS** (a Minecraft Monday game; MCC never had it)
| Action | Coins | Source |
|---|---|---|
| Find the button | 1st finder 80, then 4 less for each later finder, min 20 (each round) | OURS, modelled on TGTTOS (1st = 40 + 80) |
| Whole team found it | 15 to each member (= a 60 team pool) | OURS |

### Foot Race (`footrace`): MCC 1-6
| Action | Coins | Source |
|---|---|---|
| Finish both laps | 1st finisher 500, then 12.5 less for each later finisher (487.5, 475, ...) | W [Foot_Race](https://mcchampionship.fandom.com/wiki/Foot_Race) |
| Laps, not finishing | 0 | W |

### Grid Runners (`gridrunners`): current (since MCC 29)
| Action | Coins | Source |
|---|---|---|
| Room cleared | Team pool: fastest team 175, then 17 less per placement (158, 141, ...) | W [Grid_Runners](https://mcchampionship.fandom.com/wiki/Grid_Runners); A gr-1, gr-2 |
| Course placement | Team pool: 500, 400, 320, 255, 200, 155, 120, 95, 75, 55 | W; A gr-2 |
| Differences | **OURS**: rooms are placed by clear order, not by each team's own room time, and coins are paid as they happen, not on the end breakdown. MCC 16-22 paid 375 ... 60 for the course. | |

### Hole in the Wall (`hitw`): current (since MCC FS), **[MCC]** wall 2 (2026-12-01; was 3)
| Action | Coins | Source |
|---|---|---|
| Another player falls while you stand | 2 | W [Hole_in_the_Wall](https://mcchampionship.fandom.com/wiki/Hole_in_the_Wall); R |
| Wall survived | 2 | W; R |
| Placement | 1st 100, 2nd 70, 3rd 30. Tied players split the sum of the tied places. | W; R |

### Meltdown (`meltdown`): current
| Action | Coins | Source |
|---|---|---|
| Coin crate mined | 10 team pool | W [Meltdown](https://mcchampionship.fandom.com/wiki/Meltdown) |
| Freeze a player | 25 to the shooter, **taken back** if that player is thawed out | W |
| Team survival placement | 210, 190, 170, 150, 125, 100, 80, 60, 45, 30 (team pools) | W |
| Note | MCC plays 3 rounds; our Meltdown pays these once per game. | |
| Note (`meltdown15`) | `meltdown15` (MCC Meltdown on the 15th Anniversary facility, since 2026-12-01) plays MCC's 3 rounds. Crates and freezes are paid as they happen, and the placement table is paid **every round**, so 3 times per game. Teams still alive when a round ends tie for 1st, and teams wiped at the same moment split the sum of their places. Config `mcc15.coins` in `plugins/McmMeltdown/config.yml`. | W |

### Parkour Tag (`parkourtag`): current (P24 rules), **[MCC]** values (2026-12-01; the +10% pass is undone)
| Action | Coins | Source |
|---|---|---|
| Hunted runner, every 10 s alive | 2 | W [Parkour_Tag](https://mcchampionship.fandom.com/wiki/Parkour_Tag); R; A pt-1 |
| Any runner survives to 0:00 | 60 shared amongst the runners (60 / 3 each) (was 66) | W; R |
| Tag | 6, decreasing by 1 every 10 s (min 1) (was 7) | W; R |
| Hunter tags all runners | 42, decreasing by 7 every 10 s (was 46) | W; R |
| Your hunter clears first | 120 team pool (30 each) (was 132) | W; R |
| Bye (odd team count) | **OURS** 120 team pool (= first clear) | OURS |

### Parkour Warrior (`parkourwarrior`): coins per challenge (OURS; replaces the medal-based Dojo scoring)
Medals, the medal HUD and the team multiplier are removed. Each challenge pays straight away (reason string "Checkpoint N completed", "Bonus: <name>", "<Easy|Medium|Hard> ending finished"). Config `coins:` in `ParkourWarrior/src/main/resources/config.yml`.
| Action | Coins | Source |
|---|---|---|
| Main-line challenge (stage 1; x(1 + 0.15 per stage above 1)) | 4 (4/5/5/6/6 for stages 1-5) | OURS, base from the MCC stone medal (2) doubled because there are no medal totals |
| Bonus track 1 / 2 / 3 (bronze / silver / gold level, stage 1; same stage scale) | 8 / 14 / 22 | OURS, base from the MCC first-medal values (5 / 10 / 15) |
| Finish an ending Easy / Medium / Hard | 10 / 20 / 40 | OURS, replaces the MCC team multiplier (+0.15 / +0.35 / +0.80) |
| Full run, all 15 main + all 15 bonus tracks + Hard ending | about 75 + 330 + 40 = 445 before the event multiplier | computed |
| Map `mcc6_full` (the MCC 6 replica 1:1, one line of 24 sections, no branches): checkpoint 1..23 / finish | 4 (stage 1) .. 8 (stage 8) per checkpoint, 139 for all 23 / 40 | OURS, `config.yml` `coins.course.mcc6_full` (checkpoints list + finish); reasons "Checkpoint N completed" / "Course completed" |
| (Parkour Warrior Survivor, not built) | 5 per elimination outlived, 15 per leap, 30 for reaching leap 9, 100 for the final survivor, 30/20/15/10/5 for the first five through a leap | W Parkour_Warrior_Survivor; R |

### Race (`race`, elytra and boat races): **OURS**
| Action | Coins | Source |
|---|---|---|
| Finish | Same as TGTTOS: 40 − 1 per place; top-10 bonus 80 ... 35; team pools 100/75/50/25 | OURS (TGTTOS values) |
| Line bonus (gate maps) | Medium 5, hard 15 per section, cap 75 per round | OURS |

### Railroad Rush (`railroadrush`): current
| Action | Coins | Source |
|---|---|---|
| Track forward | 2 per block (team pool) | W [Railroad_Rush](https://mcchampionship.fandom.com/wiki/Railroad_Rush); R |
| Track-length placement | 650, 525, 475, 425, 350, 300, 250, 200, 175, 150 (team pools) | W |
| Checkpoint reached | 100 (team pool) | W; R |
| Emerald mined | 25 (team pool) | W |

### Rocket Spleef (`rocketspleef`): **OLD** Rocket Spleef game (MCC 1-13) with **[MCC]** Rocket Spleef Rush coins (2026-12-01)
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 3 (was 3.8) | R (Rush) |
| Personal elimination (last hit) | 10 (was 20) | R (Rush) |
| Placement | 150, 125, 110, 100, 90, 85, 80, 75, 70, 65 for 1st-10th (`coins.placement`); a player's place is fixed when they fall out, survivors at round end are ranked by height | R (Rush) |
| Survivors-all-one-team bonus | 0, off (`sole-team-survival`, was OURS 250); the old 2nd/3rd-last bonus (100/50) is removed | |

### Sands of Time (`sandsoftime`): MCC 8+ rules
| Action | Coins | Source |
|---|---|---|
| Gold carried out (EXIT) or banked (Sphinx, 20% fee) | 1 coin per gold coin ("the coins you escape with is exactly the amount you earn") | W [Sands_of_Time](https://mcchampionship.fandom.com/wiki/Sands_of_Time); A sot-1, sot-2 |
| Game end | A team's banked coins are split evenly amongst its players (MCC 8 change) | W History |
| Escape bonus, placement bonus | 0 (MCC has none) | W |
| Note | Our gold values (nugget 1, ingot 5, block 25, × depth) are already on the MCC coin scale. Our death rule (lose all unbanked gold) is harsher than MCC's 20% penalty; that is gameplay, not scoring. | A sot-1 |

### Sands of Time: Pyramid (`sandsoftime15`): MCC 8+ team rules on the MCC x Minecraft pyramid
| Action | Coins (base, x1.0) | Source |
|---|---|---|
| Coin stack picked up | 5 / 20 / 30 carried (map stack sizes) | map entities |
| Treasure chest (iron / gold / diamond / netherite key) | 50 / 100 / 200 / 400 carried | map entities |
| Mob kill | 3 carried | reconstruction (R) |
| Sand sacrifice (2 sand, once per altar per team) | 25 carried | D (MCC: "a few coins") |
| Bank at the Sphinx | carried x 0.80 into the team bank (20 % fee) | W |
| Walk out of the exit | carried x 1.00 into the team bank | W |
| Death | grave holds carried x 0.80 (lava/void: nothing) | W (-20 %), G (grave) |
| Locked in (team timer runs out) | carried coins lost; banked kept | W; O mcc_audit 000027 |
| Game end | team bank paid once with `addTeamCoins` (split evenly: pool / 4 per online member x short-team factor); solo sides get the whole pool | W (MCC 8) |
| Escape bonus, placement bonus | 0 (MCC has none; `coins.escape-bonus`, `coins.placement` house options) | W |
| Note | A full clear of one copy is 2,445 base (1,395 stacks + 1,050 chests), about 611 per player of a 4-team: inside MCC's range (best MCC run about 1,100). `pyramid.points-per-coin` scales everything. | PLAN_MCC_SANDS.md |

### Sky Battle (`skybattle`): current (since MCC 30)
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 2 | W [Sky_Battle](https://mcchampionship.fandom.com/wiki/Sky_Battle) |
| Personal elimination | 40 | W |
| Survive the round | 50, split across the surviving winners | W |
| Team placement | 65, 55, 46, 37, 29, 22, 16, 12, 8, 5 (team pools) | W |

### Skyblockle (`skyblockle`): classic Skyblockle
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 10 | W [Skyblockle](https://mcchampionship.fandom.com/wiki/Skyblockle); A skb-1 |
| Personal elimination | 70 | W |
| Survive the entire game | 150 | W |

### Survival Games (`hungergames`): current, **[MCC]** values (2026-12-01)
Values are MCC's one-game values. With `rounds: 2` and `scale-for-multi-round: true` every award (crates included) is divided by the number of rounds, so a whole game totals MCC's one game. Per round with 2 rounds: kill 32.5, outlive 1.5, crate 90, placement 325 ... 165.
| Action | Coins (one game) | Source |
|---|---|---|
| Personal elimination | 65 (was 150) | W [Survival_Games](https://mcchampionship.fandom.com/wiki/Survival_Games); R |
| Another player is eliminated while you are alive | 3 (was 2) | W; R |
| Coin crate | 180 team pool (was 300, not split by rounds) | R |
| Team placement | 650, 600, 560, 520, 480, 450, 420, 390, 360, 330 (team pools) (was 250 ... 130) | W; R |

### TGTTOS (`tgttos`): TGTTOSAWAF, **[MCC]** values (2026-12-01)

Owner 2026-12-01: we keep 9 rounds (MCC plays 6), so every per-round value below is MCC x0.867 (finish 35 -1 per place, top-10 69..30, team pools 87/65/43/22): the whole game pays about 1.3x MCC on purpose. Race uses the same values.
| Action | Coins | Source |
|---|---|---|
| Finish (punch the chicken) | 1st finisher 40, then 1 less per placement (was 29) | W [TGTTOSAWAF](https://mcchampionship.fandom.com/wiki/TGTTOSAWAF); R |
| Top-10 placement | 80, 75, 70, 65, 60, 55, 50, 45, 40, 35 (was 46 ... 20) | W; R |
| First four whole teams finished | 100 / 75 / 50 / 25 (team pools) | W; R |
| Checkpoint, line bonus | 0, off (`checkpoint: 0`, `bonus.enabled: false`; were OURS 2 per checkpoint, cap 10, and line bonus 5/15, cap 75) | |

## Where the numbers live
Each game reads its `coins:` section from `plugins/<Plugin>/config.yml` (Dodgebolt's is all 0). The old `points:`,
`scoring:` and `scoring-placeholder:` keys are no longer read.
So a server config that still has them falls back to the new defaults shipped in the jar. Delete the old keys
to keep the files tidy.

## Balance pass 2 (2026-12-01, from every MCC 1 coin payment)

Target: every game pays about **250 base coins per player** (before the event multiplier), so the multiplier alone
decides how much a game matters. Projected from MCC 1's payments with the current values:

| Game | MCC 1 (base/player) | Projected | Changes |
|---|---|---|---|
| Hunger Games | 272 | 249 | kill 100->150, outlive 3->2, placement ~halved (250..130): kills now ~57% of the coins (PvP over waiting) |
| Sky Blockle | 259 | ~225-260 | kill 110->220, survive-death 9->5, alive-at-end 80->100 (225 at MCC 1's 20 kills; ~260 at 26) |
| Race | 388 (9 maps) | 249 (7 maps) | finish-first 26->32, top-10 bonus x1.21 |
| TGTTOS | 391 (9 maps) | 249 (7 maps) | finish-first 26->29, top-10 bonus x1.1 |
| Hole in the Wall | 216 | 261 | unchanged (wall 3 already) |
| Rocket Spleef | 170 | 245 | unchanged (earlier pass) |
| Bingo | 185 | 244 | item tiers 55/75/100/120 -> 65/85/115/140 |
| Battle Box | 251 | 256 | round win 160->180, elimination 15->16, bye 80->90 |
| Parkour Warrior | 80 | 241 | unchanged (checkpoints already tripled) |
| Parkour Tag | 226 | 249 | tag 6->7, tag-all 42->46, team clear pool 120->132, runner pool 60->66 |
| Build Mart | 136 | 228 + partial credit | unchanged (MCC 1 under-scored: players did not know the game; per-build 50 and partial credit already in) |

Race and TGTTOS are balanced for **7 maps**; at 9 maps they pay ~29% more.

## Balance pass 3 (2026-12-01, owner's game changes + coin audit)

MCC 1 replayed payment by payment with the new rules (`python tools/mcc_results/rebalance_sim.py`, chart in
`tools/mcc_results/rebalance_demo.png`). Base coins per player, 9 Race/TGTTOS maps as in MCC 1:

| Game | MCC 1 | New | Changes |
|---|---|---|---|
| TGTTOS | 392 | 330 | checkpoint 4->2, cap 20->10, top-10 bonus x0.8 (Race/TGTTOS are allowed a bit more) |
| Race | 388 | 301 | unchanged since pass 2 |
| Parkour Warrior | 81 | 287 | skip offered after 8 falls or 90 s (was 150), unlimited, skips pay nothing |
| Hole in the Wall | 216 | 277 | difficulty curve: fast ramp in the first 2 min, then a plateau |
| Battle Box | 251 | 276 | unchanged |
| Hunger Games | 272 | 258 | only middle chests refill, crate 300 unhalved, grace 25 s |
| Rocket Spleef | 170 | 256 | rockets knock gliders down (0.5 s no glide), mid-air rocket lift /3, firework flight 0, elytras break at TNT Time |
| Parkour Tag | 227 | 246 | hunts 45 s (Dustbowl/Factory 35 s) |
| Build Mart | 137 | 246 | 15 per star per player, no order bonus or decay; gold 105; partial credit without wrong-block penalty |
| Bingo | 186 | 245 | 30 items re-tiered from MCC 1 claim data (see BingoItem.java rubric) |
| Sky Blockle | 259 | 242 | 14 min game; sudden death closes to 1 block and a height ceiling comes down |

## MCC official scoring (2026-12-01)

The games judged worse than MCC in `research/SCORING_VS_MCC.md` now use MCC's official values
(`research/mcc_official_scoring_2026-12-01.md`); changed config lines are marked `# [MCC]`. Changed: Rocket Spleef (Rush coins
with placement 1st-10th), Hole in the Wall (wall 2), Bingo, Survival Games (one MCC game split over the rounds), Ace Race,
Build Mart (20 per star, full partial credit, Employee of the Month), Battle Box, Parkour Tag, TGTTOS. Kept ours: the short-team
bonus, the event multipliers, team pool splitting, the Battle Box / Parkour Tag byes. Meltdown, Sky Battle, Grid Runners, Sands
of Time and Dodgebolt already matched. Parkour Warrior keeps its per-challenge coins. The balance passes above are superseded
for these games.

## Owner balance 2026-12-11

Owner: "Hole in the Wall is giving like nothing, Bingo so much, Battle Box like nothing, Parkour so much, Sky Battle like nothing".
MCC 2 base coins per player (multiplier divided out; a typical game ~240): TGTTOS 418 (MCC 1: 403), Bingo 316, Parkour Warrior 300,
Battle Box 222, Hole in the Wall 174. Live configs (plugins/<plugin>/config.yml) changed, each line marked "owner 2026-12-11 balance":

| Game | Change |
|---|---|
| Bingo | squares 60 -> 45, lines 75/40 -> 55/30 (x0.75, on top of the 12-07 nerf) |
| Parkour Warrior | x0.8: main 12 -> 10, bonus 8/12/16, endings 25/50/80, replica course checkpoints 10..20, finish 80 |
| TGTTOS | x0.6: finish 21, top 10 41..18, team 52/39/26/13 |
| TGTTOS + Race (2026-12-15) | finish coins dynamic like MCC: `finish-first: field` = 1st gets the number of racers, 1 less per place, minimum 1 (MCC: 40 players, 40 -> 1). Was TGTTOS 21 / Race 28 -1 per place, min 0: nobody past 21st / 28th earned anything. Top-10 bonus and team pools unchanged (still the x0.6 / x0.8 balance values) |
| Hole in the Wall | x1.4-1.5: outlive 3, wall 3, placement 140/100/45 |
| Battle Box | x1.1 (after the MCC 3 check): elimination 17, round win 175, draw 66, bye 88 |
| Sky Battle | x1.25 (after the MCC 3 check): kill 50, survive-death 2.5, alive-at-end 62, team bonus 81..6 |
| Race | x0.8 (MCC 3: 325): finish 28, top 10 55..24, team 70/52/34/18 |

MCC 3 (31 players, typical ~260) confirmed it: TGTTOS 404, Race 325, Bingo 312, Parkour Warrior 306, Rocket Spleef 260,
Survival Games 259, Battle Box 237, Sky Battle 207, Hole in the Wall 183. Check again after MCC 4.
