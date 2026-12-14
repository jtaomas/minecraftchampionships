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

## Scaling (2026-12-15): one coin system at every player count

**Target:** every MCC-coin game pays about **250 base coins per player** (before the event multiplier, the short-team boost and
the ELO nerf), within about ±20% at 20, 30, 40 and 50 players. 250 is MCC's own tuning at 40 players and what Survival Games pays.
Check with `python tools/mcc_coins/simulate.py` (averages per game at 20/30/40/50 players and how top-heavy each game is;
`--team-size 3` for trios, `--rev HEAD` for an older config set). Distribution report: `COIN_DISTRIBUTION_2026-12-15.md`.

MCC's values are written for **40 players in 10 teams** and MCC's round counts. The games keep MCC's values (so `[MCC]` in a
config is true) and scale them with four rules, set per game in its `coins:` config section (0 or missing = off):

| Rule | Config key | What it does | Used by |
|---|---|---|---|
| Ladders and top-K tables scale to the field | `field-reference: 40` | A table made for 40 players is stretched over the real field: place p of N reads MCC place 1 + floor((p - 1) x 40 / N). A full ladder keeps its range (TGTTOS, 20 racers: 40, 38, 36 ... 2); a top-K table pays the same share of the field (top 10 of 40 = the top quarter). | TGTTOS, Race (finish + top-10), Ace Race (finish + placement), Rocket Spleef (placement) |
| Team tables scale to the team count | `teams-reference: 10` | A table made for 10 teams is stretched over the real team count (place p of T reads entry floor((p - 1) x 10 / T); 8 teams: 650, 600, 560, 520, 450, 420, 390, 360). Team pools that are not split by place (SG coin crates, Meltdown crates) are x teams / 10. | SG, Sky Battle, Meltdown, TGTTOS / Race (team bonus) |
| Outlive coins scale to the field | `field-reference: 40` | "N per player you outlive": each player sees N - 1 deaths, so the total grows with N². Paid as value x 39 / (players at round start - 1). | SG, Sky Battle, Hole in the Wall, Rocket Spleef |
| Per-round values scale to MCC's round count | `rounds-reference` | Every per-round value x MCC rounds / rounds played: TGTTOS and Race x 6 / rounds (9 rounds: x0.667, 8: x0.75), Battle Box x 9 / rounds (7 rounds with 8 teams: x1.29). Survival Games already divides MCC's one-game values by its rounds (`scale-for-multi-round`). | TGTTOS, Race, Battle Box, (SG) |

The old balance factors (x0.6, x0.8, x0.867, x1.1, x1.25, x1.4-1.5) are gone. What remains on purpose, each documented in its config:
- **Ace Race:** checkpoint 7 / lap 10 (OURS); finish and placement at half MCC so the average stays ~250 and the game is no more top-heavy than TGTTOS (Gini 0.29).
- **Hole in the Wall:** wall 3 (MCC 2). The walls are what every survivor earns, so the gap to the target goes there, not to placement.
- **Bingo:** square 68 with a gentle claim-order decay (100 / 87.5 / 75 / 62.5 / 50%), lines 55 / 30.
- **Meltdown:** `game-weight: 0.8` on every award (our Laboratory has far more crates than MCC's map).
- **Build Mart:** 16 per star (owner: "build mart is fine").
- **Parkour Warrior:** per-challenge coins (x0.8 of the 12-01 values); individual, so it does not depend on the player count.
- **Parkour Tag:** MCC values; always 9 rounds and per-member pools, so it does not depend on the player count.

**Simulated base coins per player** (`simulate.py --trials 200`, teams of 4; with trios every game is within 6% of these except Bingo: 249 / 234 / 217 / 212):

| Game | Old (last real event) | N=20 | N=30 | N=40 | N=50 |
|---|---|---|---|---|---|
| TGTTOS | 210 (MCC 4) | 256 | 260 | 244 | 254 |
| Race | 280 (MCC 4) | 254 | 258 | 242 | 253 |
| Ace Race | 454 (MCC 4) | 279 | 272 | 267 | 271 |
| Survival Games | 233 (MCC 4) | 253 | 255 | 251 | 255 |
| Battle Box | 219 (MCC 4) | 245 | 247 | 262 | 248 |
| Sky Battle | 222 (MCC 4) | 228 | 227 | 225 | 226 |
| Hole in the Wall | 269 (MCC 4) | 270 | 258 | 252 | 248 |
| Rocket Spleef | 249 (MCC 4) | 273 | 278 | 270 | 276 |
| Bingo | 249 (MCC 4) | 273 | 244 | 233 | 220 |
| Meltdown | 342 (MCC 4) | 238 | 238 | 233 | 236 |
| Parkour Warrior | 300 (MCC 3) | ~237 at any N (x0.8) | | | |
| Parkour Tag | 259 (MCC 2) | ~243 at any N | | | |

**Head-to-head games and short teams (core, `TeamScoring`, owner 2026-12-15):** a short team gets its **own** automatic boost
in every game, head-to-head included (duo x2, trio x4/3); its opponent never gets it (before: both teams of a match got the larger
factor). Battle Box plays uneven matches even (the bigger side benches players, `bench-uneven-teams`) and pays every player who
played the per-member share (round win 160 = 40 each); each benched player gets the **bench share**: the average base coins of
the teammates who played that match, counted for the team total but not their individual coin count. So both sides of a match earn
the same team coins for the same result: a duo winning 2v2 with both kills = (40 + 15) x 2 players x 2 = 220; a full team winning
it = 55 x 2 played + 55 x 2 benched = 220; a full team winning 4v4 = 55 x 4 = 220. A manual `/mcm boost` still applies.

## Per game (base x1.0 coins)

### Ace Race (`acerace`): MCC shape at half value, stretched over the field, bigger checkpoints (2026-12-15)
| Action | Coins | Source |
|---|---|---|
| Finish all laps | 1st 200, 5 less per later finisher (MCC 400 / 10, halved), made for 40 racers. Stretched (`field-reference: 40`): place p of N gets place 1 + floor((p - 1) x 40 / N), so 20 racers: 200, 190, 180 ... 10 | R halved; scaling |
| Placement bonus | 1st 150, 2nd 120, 3rd 90, 4th-9th 60, 10th-14th 30, 15th-19th 8 (MCC's table halved; the top 19 of 40), stretched to the same share of the field (20 racers: the top 10) | R halved; scaling |
| Checkpoint | **OURS** 7 per checkpoint per lap (Clouds 2: 10 a lap x 2 laps; a non-finisher earns ~100) | owner 2026-12-04 / 12-15 |
| Lap (not the last) | **OURS** 10 | owner 2026-12-04 / 12-15 |
| Not finishing | only the checkpoint / lap coins | R |

### Battle Box (`battlebox`): **[MCC]** values x 9 / rounds (2026-12-15; was x1.1)
| Action | Coins (x 9 / rounds played, `rounds-reference: 9`) | Source |
|---|---|---|
| Personal elimination | 15 | W [Battle_Box](https://mcchampionship.fandom.com/wiki/Battle_Box); R |
| Round win (capture, or most centre blocks at time-out) | 160 team pool = 40 to each member who played | W; R |
| Draw | 60 team pool to both teams (15 each) | W; R |
| Bye round | **OURS** 80 team pool (half a round win; odd team count only) | OURS |
| Uneven teams | The bigger side benches players so the match is even; benched players get the bench share (their playing teammates' average, team total only). The short team gets its own boost (duo x2, trio x4/3). | owner 2026-12-15 |

Our round robin plays teams - 1 rounds (7 with 8 teams, at most 9); MCC plays 9. So every value is x 9 / rounds (x1.29 at 7).

### Bingo (`bingo`, Bingo but Fast): owner values (2026-12-15)
| Action | Coins | Source |
|---|---|---|
| Square obtained | Team pool 68 x the claim-order percentage: 1st team 100%, then 87.5 / 75 / 62.5 / 50%, every later team 50% (`bingo-placement-percent`, fractions allowed). MCC: 50/40/30/20/10/5 (owner: too punishing). Was 45 at 125% / 100%. | owner 2026-12-15 |
| Line (row, column, diagonal) | First 4 lines of a team: 55 each; the rest: 30 each, all 12 paid (team pools; MCC 200 / 100) | owner 2026-12-11 |
| Full card, PvP kill | **OURS** 0 (off) | OURS |
| Lockout Bingo (`lockout`, disabled) | **OURS**: claim 100, line 200 | OURS |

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

### Hole in the Wall (`hitw`): **[MCC]** values, outlive scaled to the field (2026-12-15; was x1.4-1.5)
| Action | Coins | Source |
|---|---|---|
| Another player falls while you stand | 2 x 39 / (players at round start - 1) (`field-reference: 40`; 2.8 at 29 players) | W [Hole_in_the_Wall](https://mcchampionship.fandom.com/wiki/Hole_in_the_Wall); R; scaling |
| Wall survived | **3** (MCC 2): the one value raised to reach the target, because every survivor earns it | owner 2026-12-15 |
| Placement | 1st 100, 2nd 70, 3rd 30. Tied players split the sum of the tied places. | W; R |

### Meltdown (`meltdown15`): **[MCC]** values, stretched, x game weight 0.8 (2026-12-15)
| Action | Coins | Source |
|---|---|---|
| Coin crate mined | 10 team pool x teams / 10 (`teams-reference: 10`: the map's crates are shared by more or fewer teams) | W [Meltdown](https://mcchampionship.fandom.com/wiki/Meltdown); scaling |
| Freeze a player | 25 to the shooter, **taken back** if that player is thawed out | W |
| Team survival placement (every round, 3 rounds) | 210, 190, 170, 150, 125, 100, 80, 60, 45, 30 (team pools), stretched over the real team count. Teams alive at the end tie for 1st; teams wiped together split their places. | W; scaling |
| Game weight | `game-weight: 0.8` on every award above (and shatter): our Laboratory has far more crates than MCC's map (MCC 4: 342 per player at 1.0) | owner 2026-12-15 |
| Config | `mcc15.coins` in `plugins/McmMeltdown/config.yml`. The dead `room` / `escape` keys are deleted. The top-level `coins:` belongs to the old procedural game. | |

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

### Race (`race`, elytra and boat races): **OURS**, exactly the TGTTOS coin system (2026-12-15)
| Action | Coins | Source |
|---|---|---|
| Finish, top-10 bonus, team bonus | Same keys and values as TGTTOS (below), with `rounds-reference: 6` (8 rounds: x0.75) | OURS (TGTTOS values) |
| Line bonus (gate maps) | Medium 5, hard 15 per section, cap 75 per round; off (`bonus.enabled: false`) | OURS |

### Railroad Rush (`railroadrush`): current
| Action | Coins | Source |
|---|---|---|
| Track forward | 2 per block (team pool) | W [Railroad_Rush](https://mcchampionship.fandom.com/wiki/Railroad_Rush); R |
| Track-length placement | 650, 525, 475, 425, 350, 300, 250, 200, 175, 150 (team pools) | W |
| Checkpoint reached | 100 (team pool) | W; R |
| Emerald mined | 25 (team pool) | W |

### Rocket Spleef (`rocketspleef`): **OLD** Rocket Spleef game (MCC 1-13) with **[MCC]** Rocket Spleef Rush coins, scaled (2026-12-15)
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 3 x 39 / (players at round start - 1) (`field-reference: 40`) | R (Rush); scaling |
| Personal elimination (last hit) | 10 | R (Rush) |
| Placement | 150, 125, 110, 100, 90, 85, 80, 75, 70, 65 for the top 10 of 40, stretched to the top quarter of the real field (20 players: 150, 110, 90, 80, 70 for 1st-5th) | R (Rush); scaling |
| Survivors-all-one-team bonus | 0, off (`sole-team-survival`) | |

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

### Sky Battle (`mccskybattle`): **[MCC]** values, scaled (2026-12-15; the x1.25 is gone)
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 2 x 39 / (players at round start - 1) (`field-reference: 40`) | W [Sky_Battle](https://mcchampionship.fandom.com/wiki/Sky_Battle); scaling |
| Personal elimination | 40 | W |
| Survive the round | 50, split across the surviving winners | W |
| Team placement | 65, 55, 46, 37, 29, 22, 16, 12, 8, 5 (team pools), stretched over the real team count (`teams-reference: 10`) | W; scaling |

### Skyblockle (`skyblockle`): classic Skyblockle
| Action | Coins | Source |
|---|---|---|
| Another player dies while you are alive | 10 | W [Skyblockle](https://mcchampionship.fandom.com/wiki/Skyblockle); A skb-1 |
| Personal elimination | 70 | W |
| Survive the entire game | 150 | W |

### Survival Games (`hungergames`): **[MCC]** values (2026-12-01), scaled to the field (2026-12-15)
Values are MCC's one-game values. With `rounds: 3` and `scale-for-multi-round: true` every award (crates included) is divided by the number of rounds, so a whole game totals MCC's one game.
| Action | Coins (one game) | Source |
|---|---|---|
| Personal elimination | 65 | W [Survival_Games](https://mcchampionship.fandom.com/wiki/Survival_Games); R |
| Another player is eliminated while you are alive | 3 x 39 / (players at round start - 1) (`field-reference: 40`) | W; R; scaling |
| Coin crate | 180 team pool x teams / 10 (`teams-reference: 10`) | R; scaling |
| Team placement | 650, 600, 560, 520, 480, 450, 420, 390, 360, 330 (team pools), stretched over the real team count | W; R; scaling |

### TGTTOS (`tgttos`): TGTTOSAWAF, **[MCC]** values scaled to the field and the rounds (2026-12-15)
`rounds-reference: 6`: every value below is x 6 / rounds played (9 rounds: x0.667). `field-reference: 40`, `teams-reference: 10`.
| Action | Coins (before the round scale) | Source |
|---|---|---|
| Finish (punch the chicken) | MCC 40 for 1st, 1 less per place at 40 racers, stretched over the field: place p of N gets 40 - floor((p - 1) x 40 / N), minimum 1 (20 racers: 40, 38 ... 2; 50 racers: 40, 39, 39 ... 1). Replaces the morning's "1st = number of racers", which made the average grow with the player count (10.5 per finisher at 20 players, 25.5 at 50). | W [TGTTOSAWAF](https://mcchampionship.fandom.com/wiki/TGTTOSAWAF); R; scaling |
| Top-10 bonus | 80, 75, 70, 65, 60, 55, 50, 45, 40, 35 for the top 10 of 40 = the top quarter of the field (20 racers: 80, 70, 60, 50, 40 for 1st-5th) | W; R; scaling |
| First whole teams finished | 100 / 75 / 50 / 25 (team pools) for the first 4 of 10 teams, stretched (8 teams: 3 bonuses; 5 teams: 100 / 50) | W; R; scaling |
| Checkpoint, line bonus | 0, off | |

## Where the numbers live
Each game reads its `coins:` section from `plugins/<Plugin>/config.yml` (Dodgebolt's is all 0). The old `points:`,
`scoring:` and `scoring-placeholder:` keys are no longer read.
So a server config that still has them falls back to the new defaults shipped in the jar. Delete the old keys
to keep the files tidy.

## Balance pass 2 (2026-12-01, from every MCC 1 coin payment) - superseded by "Scaling (2026-12-15)"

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

## Balance pass 3 (2026-12-01, owner's game changes + coin audit) - superseded by "Scaling (2026-12-15)"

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

## Owner balance 2026-12-11 - superseded by "Scaling (2026-12-15)" (history only)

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
