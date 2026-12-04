# Sidebar audit: MCC vs ours (read-only, 2026-12-04)

Scope: right-hand sidebar only, every game except Ace Race (being redone). No code was edited.
Sources: the owner's Ace Race screenshot (MCC 17), `mcc_archive` notes and frames, `HUD_AUDIT.md`, `dome/*`, `decision_dome_vod/NOTES.md`. The MCC fandom wiki returned HTTP 402 to WebFetch, so no wiki text was used. No VOD frames were grabbed: the repo already holds a clear sidebar frame or exact notes for each game. `[guess]` marks anything inferred.

Frame shorthand (under `game-plugins/research/mcc_archive/` unless stated): `BB22106` = `battle_box/bb-3/frames/_shared/022106_bb_hud_round1_wide.jpg`; `PT1756` = `parkour_tag/pt-2/frames/001756_wintertown_hud_sidebar_crop.png`; `DBlive` = `dodgebolt/db-1/frames/032253_dodgebolt_hud_live-scoreboard.jpg`; `HoFdd` = `hall_of_fame/frames/dd_0138_dome_sidebar_team_standings.jpg`; `AR17` = owner screenshot `...\images\46.webp`. Other paths are given in full.

## 0. Two eras, and which one the owner wants

The owner's example (AR17) is the **old era** (MCC 11-21):
```
MC Championship 17          (yellow, no brackets, event name + number)
Game 6/8: Ace Race          (aqua "Game 6/8:" + white name)
Map: Python's Crypt
Time left: 05:27            (RED label, white value, IN the sidebar)
<blank>
Standings: ...
```
The **new era** (MCC 24+) is `MCCP24 [7/8]: BATTLE BOX` / `MAP:` / `ROUNDS [1/9]` / `PLAYERS REMAINING` / `GAME COINS (X2.5):` / `LIVE SCORES: MCC.LIVE`, with the timer in the top bar (BB22106, HoFdd).

Ours is a hybrid. Case and font follow the old era (owner decision, `McmHud.hud`), but the structure is new-era:
- Title is the config string `MINECRAFT CHAMPIONSHIPS` (`hud.event-name`), upper case. MCC old: `MC Championship 17`.
- Game row is `[6/8] Ace Race` (grey bracket + white). MCC old: `Game 6/8: Ace Race` (aqua label + white).
- No `Time left:` row at all. `McmHud.gameLine` deletes any game line labelled `Map`, `Time` or `Time left` (McmHud.java ~l.266), and the core never adds its own. The timer lives only in the top bar.
- Header is `Game Coins: (x2.5)` in yellow. MCC old: aqua `Game Coins:` plus yellow `(x1.0)` (PT1756). This is a small colour nit.

If the owner wants the AR17 look everywhere, the core items C1-C3 below fix all games at once. The per-game sections list what remains.

## 1. Core changes (apply to every game)

| ID | Gap | Where | Change |
|---|---|---|---|
| C1 | Header format | `McmHud.sidebar()`, `State` | Title `MC Championship <n>` (config `hud.event-name` = `MC Championship 17`, no `toUpperCase`). Game row `Game n/8: <name>` with aqua `Game n/8:` and white name, instead of `[n/8] name`. |
| C2 | No `Time left:` row | `McmHud.sidebar()`, `MinecraftMondayPlugin.updateHud/hudState` | Add a timer row under `Map:`/`Round:` fed from the same `timeLeft`/`timerLabel` as the top bar: red `Time left: 05:27` while playing, aqua `Game begins: 01:23` before start, pink `Next Round: 00:08`, pink `Select Hunter: 00:08`, pink `Next Shrink: 01:55`. Add `State.timerLine` (label, mm:ss, label colour). Remove the `Time`/`Time left`/`Map` drop in `gameLine`, or keep the drop and let the core be the only source. Then decide per game whether the top bar stays (new era) or is hidden (old era). Old-era MCC had no top bar. |
| C3 | Per-player standings rows (see section 3) | `McmGameContext`, `McmHud` | New API `setSidebarRows`. |
| C4 | Game line cap | `McmHud.java` ~l.176 | `left.size() < 6` counts the game row and `Map`, so a game gets 3-4 own lines. AR17 shape needs about 11 rows. Raise the cap (15 entries are available) or let the footer/rows API bypass it. |
| C5 | `Round:` colour/format | `McmHud.rounds()` | Matches MCC old (green `Round:` + `2/9`). New-era `ROUNDS [1/3]` pips with placings are not implemented. Optional. |

## 2. Per game

Notation: "Core" = `McmHud` / `MinecraftMondayPlugin`; "Game" = the game plugin. Every game also gets the core coin block: `Game Coins: (xN)`, top 4-5 team rows with viewer's neighbours, then `Your Coins: n`. MCC old shows 4 rows plus `Your Coins` for some games, so this block is the same everywhere. Only deviations are listed.

### Survival Games
- **MCC (new era)** [`survival_games/sg-2/notes.md` s3, frame `survival_games/sg-2/frames/024855_dappled-farm_border-alert-hud.jpg`]: `MCC: FS (8/8): SURVIVAL GAMES` / `MAP: WORLD OF CARS - DAPPLED FARM` / `PLAYERS REMAINING: 27/40` / blank / `GAME COINS (X3.0):` + 5 rows / `LIVE SCORES: MCC.LIVE`. No kills, teams or phase rows.
- **MCC (old, MCC 19, `sg-2/notes.md`)**: `MCC Championship 19` / `Game 8/8: Survival Games` / `Map: Snowy Living` / `GAME COINS (X3.0)` / `Players Alive: 13/40` / `Teams Alive: 7/10` / `Your kills: 0`.
- **Ours** (`SurvivalGamesGame.updateSidebar`, l.1673-1682): `Round: n/N` (only if several maps), `Map:`, `Players Remaining: a/N` (green). The core also hard-codes `Phase:`, `Border:`, `Players remaining:` lines for the built-in `sg` Blitz in `MinecraftMondayPlugin.hudState` (l.~4311), which are not MCC.
- **Diff**: game plugin already matches the new era. HUD_AUDIT #13 (drop Phase/Border/Teams) is done in the plugin. Missing only for the old-era target: `Teams Alive`, `Your kills`.
- **Change**: Game. Old-era target: add `Teams Alive: a/10` and `Your kills: n` (the latter is per player, so it needs C3 or the footer API). Core: delete the `Phase:`/`Border:` lines for the built-in SG (hudState).

### Sky Battle (`SkyBattleMcc`)
- **MCC (new era)** [`sky_battle/sb-2/notes.md` s4; frame `sky_battle/sb-1/frames/001110_blizzard_bridge_border.jpg`]: `MCC: AZ [4/6]: SKY BATTLE` / `MAP: BLIZZARD` / `ROUNDS [2/3]` with `[37th]` ticks / `PLAYERS REMAINING: 37/40` / `GAME COINS (X2.0):` 4 rows / footer. Timer top centre; kills `2 ⚔` top right.
- **Ours** (`MccSkyBattleGame.updateSidebar` l.~637-648): `Rounds: n/N` (becomes `Round: n/N`), `Players Remaining`, `Teams Alive`, `Top kills: name (n)`. Footer (`setSidebarFooter`, l.161): `Gold: n`, `Diamonds: n`. Because a footer is set, the core shows only the viewer's own team coin row and drops `Your Coins`.
- **Diff**: `Teams Alive` and `Top kills` are extra (the old-era SB-like games, e.g. SG, did show `Teams Alive`). Gold/Diamonds footer is an owner decision (2026-12-01) and replaces the MCC top-5 coin rows. Per-round placing ticks missing.
- **Change**: Game: drop `Top kills`; keep `Teams Alive` only if old era. Keeping the footer means the coin block shrinks to one row: this is a deliberate departure. Better long-term: gold/diamonds as action-bar or the top-right counter (guess: MCC Sky Battle has no gold/diamond economy, that is the owner's Skymart).

### Battle Box
- **MCC (new era)** [BB22106, `battle_box/bb-1/notes.md`]: `MCCP24 [7/8]: BATTLE BOX` / `MAP: SPLASH` / `ROUNDS [1/9]:` + `[/]` ticks (placings when done) / blank / `GAME COINS (X2.5):` 5 rows with dot leaders / `LIVE SCORES: MCC.LIVE`. Timer top bar `GAME STARTING IN: 00:04`. Kills/deaths top right.
- **Ours** (`BattleBoxGame.updateHud` l.1521-1547): pre-game `Sides: n Rounds: n`, `Starting soon...`, `Next: <theme>`; in play `Round n/N`, phase line (`Kit select` / `Fight! m:ss` / `Round over`), 2-3 `matchLine`s or `+n more matches`, `Top: name (k)`.
- **Diff**: MCC has no phase line, match rows or top-fighter row; the sidebar is global. Our match rows are per-pair, which MCC does in the action bar. `Fight!` with an elapsed clock duplicates the top bar.
- **Change**: Game: reduce `lines` to `Round n/N` only (map comes from the core). Move the matches and `Top:` to the action bar/chat (README already says matchup is on the action bar). Core: C5 optional round ticks.

### TGTTOS
- **MCC (old)** [`tgttos/tg-1/notes.md`]: `MC Championship <n>` / `Game x/8: TGTTOS` / `Map: <map>` / `Round <n>/6` / `Game Coins` + rows / `Players Finished: n/40` (and `Team Coins`, `Your Coins`); `Time left 01:29` is in the green top bar for this game.
- **Ours** (`TgttosGame.sidebar` l.1777-1792): `Round n/6`, `Map:` (dropped by core, re-added by core), `Players Finished: a/N`, then `Building map...` / `Time skip!` / `Next map soon...`.
- **Diff**: effectively matches MCC; extras `Building map...`, `Next map soon...`, `Time skip!`. Header issues are core (C1).
- **Change**: Game: drop the three extra status lines (put `Time skip!` in chat/title). Nothing else.

### Hole in the Wall
- **MCC (new era)** [`hole_in_the_wall/hitw-1/frames/020315_dehef_hud_round1.jpg`, `hitw-1/notes.md` s2, `hitw-2/notes.md` s4]: `MCC: FS (7/8) HOLE IN THE WALL` / `MAP: MAGIC COUNCIL` / `ROUNDS (1/3)` / `PLAYERS REMAINING: 40/40` / `DIFFICULTY: VERY EASY` (2025: `WALLS: EASY / 50%`) / `GAME COINS (x2.5)` 4 rows / footer.
- **Ours** (`HoleInTheWallGame.updateSidebar` l.1373-1381): `Rounds: r/R`, `Players Remaining: a/N`, `Difficulty: X`.
- **Diff**: none in content. Order and text equal MCC. Only the header and `Rounds` format (core `Round: r/R` green vs MCC `ROUNDS (r/R)`).
- **Change**: none (Game). Core C1/C5 only.

### Parkour Tag
- **MCC (old)** [PT1756; `parkour_tag/pt-2/notes.md` s1-2]: `MC Championship 13` / `Game 1/8: Parkour Tag` / `Map: Winter Town` / `Round: 2/9` (green) / `Select Hunter: 00:08` (pink; later `Match starts`, red `Time left: 00:16`, pink `Next Round: 00:08`; pre-game aqua `Game begins: 00:34`) / blank / `Game Coins: (x1.0)` 4 rows / blank / `Runners alive:` then one row per team: team icon + `●●●` dots.
- **Ours** (`ParkourTagGame.updateSidebar` l.1419-1436): `Map:`, `Round: n/9`, `Runners alive:`, then rows `TeamA ●●● | TeamB ●●●` (two teams per line, max 2 rows then `+n more arenas`). Phase/countdown only on the top bar.
- **Diff**: no phase/timer row (C2). Two teams per row with `|`; MCC one team per row with its icon. Rows are capped at 2, so most teams are invisible (MCC shows all remaining teams, 10 rows in the 20-team layout).
- **Change**: Core C2 gives the phase row with the correct colours. Game: one `Runners alive:` row per team using the C3 per-team row API (icon + dots); show every team that still has runners.

### Parkour Warrior
- **MCC (new era)** [`parkour_warrior/pw-1/notes.md` l.74-90]: `MCC: SB [5/8]: PARKOUR WARRIOR` / `TEAM MULTIPLIER: xN` / `MAIN CHALLENGES LEFT: n/15` / `MEDALS OBTAINED:` 4-5 team rows (icon, name, three medal counters) / footer. Top bar `TIME LEFT`.
- **MCC (original, MCC 8)** [`pw-1/notes.md` l.138]: event, `Game 1/8: Parkour Warrior`, `Time left: MM:SS`, `Game Coins: (x1.0)`, 10 team ranks, `Your Coins: N`.
- **Ours** (`ParkourWarriorGame.updateHud` l.981): no own lines (`List.of()`); core header + `Map: <title>` + Game Coins block. Owner decision 2026-11-30: own coins and challenges left are a persistent action bar.
- **Diff**: new-era MCC shows `Main Challenges Left` and a medals table in the sidebar. We removed them on purpose. For the old-era target we already match, except `Time left` (C2).
- **Change**: none in Game for old era. If new era: add `Main Challenges Left: n/15` per player (needs per-player rows, C3) and `MEDALS OBTAINED:` via C3 (needs a medal-count column).

### Build Mart
- **MCC (new era)** [`build_mart/bm-2/REFERENCE_IMAGES.md` U02 = `build_mart/bm-2/frames/ui/02_build_slots_sidebar.png`; notes l.145]: `MCCP24 (1/8): BUILD MART` / `GAME COINS (X1.0):` rows (`1. [icon] Lime Llamas ..... 402 [coin]`) / blank / green `BUILD SLOTS:` / `↳ Empty Plot #1..#3` or `↳ <build> (x2 ★)` / footer. No `MAP` row seen in that crop.
- **Ours** (`BuildMartGame.updateSidebar` l.1559-1576): `Gold in: mm:ss` (or `Gold: <name> mm:ss`) as game line; footer `buildSlotLines` = `BUILD SLOTS:` + 3 plot rows. With a footer the core shows the viewer's own team row only and no `Your Coins`.
- **Diff**: the footer matches U02. `Gold in:` is extra (guess: MCC shows the gold timer in a hologram/top bar, not found in sidebar frames). Core adds a `Map:` row MCC may not show.
- **Change**: Game: remove `Gold in` from the sidebar (to action bar or top bar). Core: allow a game to suppress `Map:` (`State.map = null` already hides it; the core uses `currentMapTitle()` or feedback map id).

### Rocket Spleef
- **MCC (old)** [`rocket_spleef_old/frames/vod_mcc13/admin_0225s_tnt_time_night.png`, HUD_AUDIT l.200]: `MC Championship 13` / `Game 6/8: Rocket Spleef` / `Map` / `Round: 1/3` / red `TNT Time starts in: 00:01` (then `Time left`) / `Game Coins` / `Players Alive: 38/40` / `Teams Alive: 10/10` / `Your kills: 0`.
- **MCC (new, Rocket Spleef Rush)** [`rocket_spleef_rush/rsr-2/frames/hud_panel_map-rounds-coins.jpg`]: `MCC: TCC [5/8]: ROCKET SPLEEF RUSH` / `MAP: OVERLODE` / `ROUNDS [2/3]: (31st) [check]` / `PLAYERS REMAINING: 40/40` / `GAME COINS (x2.5):` 4 rows / footer.
- **Ours** (`RocketSpleefGame.updateHud` l.820-851): `Round: r/R`, `Map:`, red `TNT Time starts in: m:ss` (while active), `Players Alive: a/N`, `Teams Alive: a/N`.
- **Diff**: matches old era except `Your kills` (missing) and `Time left` row after TNT time (C2). Against the new era: `Players Remaining` wording and no `Teams Alive`.
- **Change**: Game: add `Your kills: n` via C3 (per player). Core C2 provides `Time left` / `TNT Time starts in`. Decide label `Players Alive` (old) vs `Players Remaining` (new).

### Bingo (ours, no MCC reference)
- **MCC**: none (HUD_AUDIT: not in the MCC archive; judged against the shared language only).
- **Ours** (`BingoGame.updateSidebar` l.955-975): header `Items | Lines` (or `Unclaimed: n/25` in lockout) + up to 4 ranked rows `<side label> n | lines`. `Preparing the world...` before start.
- **Diff**: n/a. To match the shared MCC language use `1. [icon] Team ..... n` rows via C3, plus `Time left` (C2).
- **Change**: Game: switch to C3 rows once available. Low priority.

### Grid Runners (`Mcc15Game`, `MrGame`, replica, `GridRunnersGame`)
- **MCC (old)** [`grid_runners/gr-1/notes.md` s3; frames `grid_runners/gr-1/frames/hud_scoreboard_mcc29_crop.jpg`, `0256_HUD_scoreboard_mcc16.jpg`]: `MC Championship 17` / `Game 4/8: Grid Runners` / `Time left: 10:26` (or `Game begins: 01:23`) / blank / `Rooms Completed: (x2.0)` then `1. <icon> Yellow Yaks 3/8` ... 4 rows / footer. MCC 25 adds `Current Room: <name>` and `Time: MM:SS` per player.
- **Ours** (`GrHud`, `Mcc15Game.footer` l.1382+, `MrGame.footer` l.785+): game lines empty; footer `Room n/8: <name>` / `Room Time: mm:ss` / `Goal: ...` / blank / `Rooms Completed:` + dotted rows `1. Name ..... 5/8`. Because a footer is set, the core coin block shows only your team's row (no Game Coins top-4), then the footer.
- **Diff**: MCC replaces the coin block with `Rooms Completed: (x2.0)`; we show both (coin row + rooms block) and no multiplier on the rooms header. `Time left` missing (C2). Per-player room block is MCC 25 and correct.
- **Change**: Game: put `(x2.0)` on the `Rooms Completed:` header (needs `ctx` multiplier: core `McmCoins.formatMultiplier`, available). Core: option `State.hideCoinBlock` so a game may replace the coin block (then drop the one leftover team row). Old `GridRunnersGame.updateSidebar` (l.521-544) uses `Rooms Completed:` + `label: n/8` rows; same fix.

### Sands of Time
- **MCC (old, MCC 17)** [`sands_of_time/sot-2/notes.md` l.303]: `MC Championship 17` / `Game 5/8: Sands of Time` / `In Game` / `Your Coins: N` / `Team Coins: N` / `Banked Team Coins: N`. (MCC 33 MCC-Live overlay: `MCC33 (8/8): SANDS OF TIME` / `MULTIPLIER: X3.0` / `YOUR COINS` / `TEAM COINS` / `BANKED TEAM COINS` / `LIVE SCORES`.) No timer HUD during play.
- **Ours, pyramid version** (`PyramidGame.hud` l.1631-1652, `footer` l.1665): game lines = per-team `<team> <banked> · INSIDE n/OUT/LOCKED` (max 5 rows); footer = `YOUR COINS`, `TEAM COINS`, `BANKED TEAM COINS` + teammate status icons. **Original dungeon version** (`SandsOfTimeGame.hud` l.812-832): rows `<side> ⌛mm:ss` (hourglass per side).
- **Diff**: the footer matches MCC exactly (upper case; MCC old is `Your Coins:`). The per-team list is our addition (replaces the missing 3D gauge, documented). With the footer set, the Game Coins block shrinks to your team row.
- **Change**: Game: capitalisation `Your Coins: n` / `Team Coins: n` / `Banked Team Coins: n` in old era; optional remove per-team rows (guess: MCC players read the sand gauge instead). Core: MCC `In Game` row has no timer: after C2 the timer row must stay hidden for SoT (the existing `setTimerLabel("", false)` should suppress it).

### Meltdown (`Md15Game` MCC-15 version, `MeltdownGame` original)
- **MCC (old)** [`meltdown/notes.md` l.124; frames `meltdown/frames/mcc26_timeline_sheet_*.png`]: `MC Championship NN` / `Game n/8: Meltdown` / `Round: 1/3` / `Time left: 04:20` (`Next Round: 00:08` between) / blank / `Game Coins: (x1.0)` rows / `Team: ●●●●` (one dot per teammate: white alive, aqua frozen, hollow out).
- **Ours, Md15** (`Md15Game.updateHud` l.905-941): `Round: r/R`, `Teams alive: a/N`, `Players alive: n`, `Next: <headline> mm:ss`, red `OVERTIME`. Footer `teams.dots(...)` = the `Team: ●●●●` row (core coin block then shrinks to your team row, no `Your Coins`).
- **Ours, original** (`MeltdownGame.updateSidebar` l.944-965): `Alive`, `Sides alive`, `Freezing:`, `Rooms frozen`, `Next freeze`, `Coin crates`.
- **Diff**: Md15 has 3 game lines MCC does not have (`Teams alive`, `Players alive`, `Next:`); no `Time left`. The original has 6 extra lines (not MCC).
- **Change**: Game: Md15 drop `Teams alive`, `Players alive`, `Next:`; keep `Round` and the `Team:` dots footer. Original: reduce to `Round`, `Players Remaining`. Core C2 for `Time left`.

### Dodgebolt
- **MCC** [`DBlive`, `dodgebolt/db-1/notes.md` s5]: red top strip `MCC: PROJECT G.L.O.P.: THE FINAL DUEL` plus pips/heads. Sidebar (new era) = `MCC: PG: DODGEBOLT` / `1. [icon] Aqua Axolotls ..... 13882 [coin]` / `2. [icon] Cyan Coyotes ..... 13188 [coin]` / `LIVE SCORES: MCC.LIVE`. These are the **event totals of the two finalists**, not game coins. No Round, Map, multiplier.
- **Ours** (`DodgeboltGame.updateSidebar` l.1210-1224): `Round r/N`, only for players without the pack the pips and heads rows, `Arrows in play: n`, `Arena shrunk: a/b`, `CHAMPIONS DECIDED`. The core also adds the `Game Coins: (x1.0)` block with per-game deltas (coins are off for Dodgebolt via `coins.event-multiplier.no-coin-games`) and `Your Coins`.
- **Diff**: wrong coin block (per-game zero rows with the `Game Coins:` header vs `1./2.` event totals), plus 2-3 extra lines (`Round`, `Arrows`, `Arena shrunk`).
- **Change**: Core: when `no-coin-games` contains the current game, show a titled block `<Event>: Dodgebolt` with event totals (`overallSideTotals()`) of the finalists, no `Game Coins` header, no `Your Coins`. Game: remove `Arrows in play` and `Arena shrunk` (action bar). Round is already in the strip pips.

### Decision Dome
- **MCC** [`HoFdd`; `decision_dome_vod/NOTES.md` s5.3; `dome/mechanics_vote/frames.md` rows `f_1650`, `f_1668`]: new era: `<EVENT NAME>` (e.g. `DOUBLE DATE` / `MCC: FALL STARS`) / `1. [icon] Aqua Axolotls ..... 11880 [coin]` ... top 5 (10 in older events) / blank / `LIVE SCORES: MCC.LIVE` / `PLAY: PLAY.MCCISLAND.NET` / `MERCH: MCC.STORE`. Old era (MCC 6-15): `Game 1/8 ... Back to Hub: 00:17` -> `Voting begins in: 00:01` / `Players: 40/40` / `Your team: Spectators` / `Voting closes in: 00:13` / `Game chosen in 00:03`, then `Game 2/8: <name>` / `Game begins: 01:35`. Never a vote list.
- **Ours**: the dome is the `GameType.LOBBY` HUD (the DecisionDome plugin sets no sidebar; `DomeSession` drives only the top bar via `Phase.hudLabel`: `VOTING BEGINS IN`, `VOTING CLOSES IN`, `GAME CHOSEN IN`, `TELEPORTING IN`). Sidebar: `Team: <icon> <name>`, `Players Online: n`, blank, `Event Coins:` rows, `Your Coins: n`.
- **Diff**: new-era MCC has event name only + standings + ads; no `Team:`/`Players Online`/`Your Coins`. Old-era had `Players: 40/40` and `Your team` (so ours is a 2020 hub layout).
- **Change**: Core: in the dome (`mcc_dome` world) or whenever MCC mode is on, drop `Team:`/`Players Online:` and `Your Coins`; show title = event name and top-5 rows, optionally the ad lines. The vote timer stays on the top bar (new era) or goes into a core timer row (C2, old era `Voting closes in:`).

### Hub / lobby
- **MCC (2026, `HoFdd`, `hall_of_fame/notes.md` l.42)**: same as the dome: event name, top-5 team standings, `LIVE SCORES`, `PLAY`, `MERCH`. **2020 hub (MCC 11/12)**: `Players n/40`, `Your team`, `Event Coins` with placing, `Lifetime Coins`. Note MCC 20 moved individual standings out of the sidebar.
- **Ours** (`McmHud.sidebar` lobby branch l.157-160, `hudState` lobby): `Team: <icon> <name>` / `Players Online: n` / blank / `Event Coins:` rows / `Your Coins: n`. Title `MINECRAFT CHAMPIONSHIPS`.
- **Diff**: follows the 2020 shape; the 2026 hub has no team/online/own-coins lines.
- **Change**: Core only; same item as Decision Dome. Optional ad lines (HUD_AUDIT C9 says not to replicate ads: skip).

## 3. Core API additions for MCC-style standings rows

Needed so a game can show `1. <icon> Name value` with your own row on top (AR17: your row first, blank line, then the top 3 with gaps; Parkour Tag per-team dot rows; Rocket Spleef/SG `Your kills`). Today the game can only supply plain legacy strings (`setSidebarLines`) and a per-viewer footer. The core re-colours or mangles anything that is not `Label: value` (`McmHud.gameLine`; HUD_AUDIT #3). Rank rows pass through `segments()` and lose icons and dot leaders.

Proposed (`McmGameContext`, default no-ops for older cores; core: `McmHud`):

1. `setSidebarRows(Function<UUID, SidebarBlock> perViewer)` where
   - `SidebarBlock(String header, List<Row> rows)` and `Row(int rank /* 0 = unnumbered */, String sideKeyOrPlayerUuid /* icon + colour resolved by core */, String value /* "04:33.00", "+4.25s", "3/8", "●●●" */, boolean highlight)`.
   - The core renders `rank. [team icon] Name ..... value` with the team colour and dot leaders (reuse `coinRows` code), and the player icon `McmHud.PLAYER` for solo rows.
   - A block may be tagged `own-first` so the viewer's row is emitted first, then a blank line, then the ranked list (AR17), and `maxRows`.
2. `setSidebarSections(Function<UUID, List<SidebarSection>>)` (generalisation: several blocks per viewer, each with a header, plus plain `label/value` rows such as `Lap: 3/3`, `Total Time`, `Best Lap`). Replaces the footer; `setSidebarFooter` stays for compatibility.
3. `Row` value colour option: `Row.valueColor` (gaps `+4.25s` white, DNF red, finished green tick).
4. Core timer row (C2): `setTimer(.., label)` already carries the label; add `ctx.setSidebarTimer(boolean show)` so SoT (no timer), Dodgebolt and the dome can opt out, and games can opt into the old-era row (`Time left`) while hiding the top bar (`ctx.setTimerBar(false)`).
5. `ctx.setCoinBlock(CoinBlockMode)` with modes `GAME_COINS` (default), `HIDDEN` (Grid Runners `Rooms Completed`, Parkour Tag if replaced), `EVENT_TOTALS_FINALISTS` (Dodgebolt). Today only a footer implicitly changes the block (own team only).
6. Remove or raise the `left.size() < 6` cap (`McmHud.java` ~l.176) for the rows/sections API (up to 15 entries total).
7. Header: `State.eventShort` + `eventNumber` (from config `hud.event-name`, now an arbitrary string) and a switch `hud.style: old|new` selecting `MC Championship N` / `Game n/8: X` vs `MCC: XX [n/8]: X` and the timer row vs top bar. The era switch makes the target explicit.
8. Per-viewer extras (`Your kills: n`, `Lap: 3/3`) are covered by item 2 plain rows.

## 4. Top 5 most visible mismatches (all games)

1. **No `Time left:` (or phase timer) row in the sidebar.** MCC old era shows a red `Time left: mm:ss` under Map/Round in every game (AR17, PT1756, Meltdown, GR, SKB, RS old, PW original); ours puts the time only in the top bar. Core C2.
2. **Header format.** `MINECRAFT CHAMPIONSHIPS` / `[6/8] Ace Race` vs `MC Championship 17` / `Game 6/8: Ace Race` (aqua label). Visible in every game. Core C1 + config.
3. **Per-team standings rows.** Parkour Tag packs two teams per row with `|` and caps at 2 rows (MCC: one team per row with icon, all teams); no own-row-first or per-player rows anywhere. Needs the `setSidebarRows` API (section 3).
4. **Dodgebolt and Decision Dome/hub coin blocks.** Dodgebolt shows an empty `Game Coins` block plus 2-3 extra lines; MCC shows just the two finalists' event totals. The dome/hub shows `Team:`, `Players Online`, `Your Coins`; MCC shows only the event name, top-5 standings and ads.
5. **Extra non-MCC lines in several games.** Battle Box (phase, match rows, `Top:`), Meltdown Md15 (`Teams alive`, `Players alive`, `Next:`), Meltdown original (6 lines), Sky Battle (`Teams Alive`, `Top kills`), Build Mart (`Gold in`), TGTTOS (status text), and Grid Runners keeps a leftover Game Coins row next to `Rooms Completed` (no `(x2.0)`).
