# HUD audit: our server vs the real MCC HUD

Read-only audit, 2026-11-29. No code, config, pack or world was changed and no server was started.

**Method.** I read `plugin-src/com/mcm/McmHud.java`, `McmFx.java`, `Callout.java`, the core HUD loop (`MinecraftMondayPlugin.java:3877-3955`) and the HUD code of every game plugin. I compared them with MCC frames I opened myself (named below as evidence) and with the archive notes (`research/mcc_archive/*/notes.md`) and `game-plugins/ANIMATIONS.md`. Evidence tags: **[frame]** = I looked at the image; **[notes]** = archive notes/wiki text only; **[unverified]** = could only be judged by running it (see "Check in game").

**Verdict words.** match / differs / missing / extra / intended (owner decision or documented design choice).

**Frame shorthand** (all under `game-plugins/research/mcc_archive/` unless noted): `BB22106` = `battle_box/bb-3/frames/_shared/022106_bb_hud_round1_wide.jpg`; `BB21519` = same folder `021519_bb_standby_banner_thermo.jpg`; `PT1756` = `parkour_tag/pt-2/frames/001756_wintertown_hud_sidebar_crop.png`; `PT1810` = `.../001810_wintertown_starting_countdown.jpg`; `HITW0315` = `hole_in_the_wall/hitw-1/frames/020315_dehef_hud_round1.jpg`; `RSRpanel` = `rocket_spleef_rush/rsr-2/frames/hud_panel_map-rounds-coins.jpg`; `RSRold-tnt` = `rocket_spleef_old/frames/vod_mcc13/admin_0225s_tnt_time_night.png`; `RSRold-reload` = `.../tommy_0114-0133s_reload_actionbar_5fps.png`; `DBtop` = `dodgebolt/db-1/frames/hud_detail_top-banner_rosters.jpg`; `SGborder` = `survival_games/sg-2/frames/024855_dappled-farm_border-alert-hud.jpg`; `SBborder` = `sky_battle/sb-1/frames/001110_blizzard_bridge_border.jpg`; `BM05` = `build_mart/bm-2/frames/ui/05_build_completed_feedback.jpg`; `GRroom` = `grid_runners/gr-2/frames/hud/hud_room_complete_overlay_mcc32.jpg`; `SKB1712` = `skyblockle/skb-1/frames/mcc4_001712_skyblockle_border_shrinking_eggs_hud.jpg`; `SoTbar` = `sands_of_time/sot-2/frames/37_bossbar_sand_timer_starts.png`; `HoFdd` = `hall_of_fame/frames/dd_0138_dome_sidebar_team_standings.jpg`; `AR-clouds2` = `research/existing_maps/video_clouds2/frames/01_countdown_12s.png` and `05b_hud_detail_65s.png` (fan recreation, weak evidence).

**Scope facts.**
- **Sky Battle has no game plugin.** `game-plugins/SkyBattle/src` only holds the map/loot "view" plugin (`view/SkyBattleViewPlugin.java`); the playable v1 is in `_shelved/`. There is no HUD to audit; the MCC reference for the future build is in the SB section.
- **Ace Race has no MCC archive** (`mcc_archive/ace_race/` is empty by design); only the Clouds 2 fan recreation exists as reference, so Ace Race can only be judged against `AceRace/SPEC.md` s7 and the two fan frames.
- **Find the Button, Foot Race, Bingo, Meltdown, Railroad Rush are not in the MCC archive** (the READMEs say they are ours or MCCI-only); they are judged only against the shared MCC sidebar/timer language.
- The MCC archive has two eras of sidebar. **Old (MCC 11-21, vanilla font):** `MC Championship 13` / `Game 1/8: Parkour Tag` / `Map:` / `Round:` / `Time left:` / `Game Coins: (x1.0)` / 4 coin rows [PT1756, RSRold-tnt, SKB1712]. **New (MCC 24+, MCC pixel font, all caps):** `MCCP24 [7/8]: BATTLE BOX` / `MAP:` / `ROUNDS [1/9]` ticks / `PLAYERS REMAINING` / `GAME COINS (X2.5):` / 4-5 rows with dot leaders / `LIVE SCORES: MCC.LIVE`, and the timer moves to a top-centre bar [BB21519, BB22106, RSRpanel, SBborder, SGborder, HITW0315]. Our core sidebar follows the new layout but in the old font/case (owner decision, see "Intended").

---

## 1. Ranked top 15: most visible mismatches across all games

Ranked by how often a player sees it and how obviously it differs from MCC.

| # | Mismatch | Games hit | MCC evidence | Ours | Fix |
|---|---|---|---|---|---|
| 1 | **Top bar always says `TIME LEFT: mm:ss`**, also while it is a pre-game countdown, hunter select, intermission or drop-in. MCC labels it per phase: `GAME STARTING IN: 00:20`, `SAND TIMER STARTS: 00:16`, `GRACE PERIOD`, `NEXT SHRINK`, `SHRINKING`, `VOTING CLOSES IN`. | all except Survival Games | BB21519 (`GAME STARTING IN: 00:20`), SoTbar, SGborder (`SHRINKING: 00:28`), HoFdd (`VOTING CLOSES IN: 00:18`) | core `MinecraftMondayPlugin.java:3904` passes `timerLabel != null ? timerLabel : "TIME LEFT"`; only SG ever calls `setTimerLabel` (`SurvivalGamesGame.java:950`) | Add a phase label to the games' `setTimer` calls (or a `setTimer(sec, total, label)` overload): `GAME STARTING IN` before every first round, `NEXT ROUND IN` between rounds, game-specific names after. Cheap and visible in every game. |
| 2 | **Games bypass `McmFx.title`/`actionBar` and show titles in the plain font**, so title/action-bar text is in two fonts depending on the game (MCC's pixel font is applied only through `McmFx.hudFont`). | Bingo (15 direct calls), SandsOfTime (22), FootRace (11), HoleInTheWall, ParkourTag, RocketSpleef, GridRunners, BuildMart, SurvivalGames (`sendTitle`), Dodgebolt (2), SkyBlockle (1) | BB22106, AR-clouds2 (all MCC titles in the pixel font) | `McmFx.java:76-117` applies `mcc:hud`; e.g. `HoleInTheWallGame.java:1174-1188`, `ParkourTagGame.java:1581-1584`, `SandsOfTimeGame.java:345`, `RocketSpleefGame.java:409` call Adventure directly | Route every direct `showTitle`/`sendActionBar`/`sendTitle` through `McmFx.title/actionBar`. Check in game first which font the pack actually draws for titles (see "Check in game"). |
| 3 | **Sidebar rows that are not "Label: value" get mangled by `McmHud.gameLine`**: a line like `1. Alice L1 20%` (Foot Race, Parkour Warrior top-3, Survival "rank" style rows) is split into label `1.` + value and drawn as `1.: Alice L1 20%` in aqua; team/player colours of the game are dropped. Team-label lines (Grid Runners, Build Mart, Sands of Time) lose the team colour. | FootRace, ParkourWarrior, BuildMart, GridRunners, SandsOfTime, Dodgebolt, Battle Box, FindTheButton | PT1756 (rows are `rank, icon, name in team colour .... value`) | `McmHud.java:243-273` (`SEG.split` branch at 257-262; label recoloured at 271) | Give games a structured API (`ctx.setSidebarRows(rank, sideKey, value)`), or make `gameLine` keep the game's own colours when the line has no colon. Judge by running (see Check in game). |
| 4 | **Dodgebolt: the `MCC: <EVENT>: THE FINAL DUEL` banner with round-win pips and team heads is a red top bar in MCC; ours puts it into the sidebar** (`THE FINAL DUEL  Round n`, a pip line, a heads line, extra `Arrows in play`, `Arena shrunk`). | Dodgebolt | DBtop (red strip, gold wings, event + `THE FINAL DUEL`, pips and heads under it) | `DodgeboltGame.java:1054-1066` | Build the strip as a boss-bar-style title (needs pack art) or at least keep the pips/heads in the action bar and drop the duplicate sidebar rows. |
| 5 | **No dark plate and no coloured fill line on the top timer.** MCC's bar is a dark translucent strip with a thin coloured fill line (yellow before the game, green for the second stage, red late). We show text only. | all | BB21519 (strip with yellow fill under the text), BB22106, SoTbar | `McmHud.java:351-358`; `_candidates/pack/build_pack.py:148-189` hides every boss-bar sprite ("MCC shows only the bar's title" is not what the frames show) | Re-enable the boss-bar sprites in the pack with a dark plate and fill in 3 colours, or draw them through a font glyph behind the text (`PK/mcc/font/boss_bar.json`). |
| 6 | **Rocket Spleef reload is the XP bar/level, not MCC's action bar** `Reloading (2/3): ██████░░░░` with colour bands and `✦ Reloaded! (3/3) ✦`. No TNT warning bar (`TNT Time starts in 1s` boss bar at the top), no `Teams Alive`, no `Your kills`. | Rocket Spleef | RSRold-reload, RSRold-tnt | `RocketSpleefGame.java:472-492` (`setLevel`/`setExp`), `:733-756` | Send the reload action bar per player (the data is already tracked in `ammo`/`reloadLeft`); add the TNT-warning bar and the two sidebar lines. |
| 7 | **Pre-game and round cards are chat or a gold `Round N` title instead of MCC's cards** (MCC: black/maroon round card, `Round n:` over `TeamA vs TeamB`, `Starting in` + number). Battle Box, Dodgebolt use gold `Round N`. | BB, DB, Tgttos/Race (`Round over` yellow), SG, others | PT1810 (`Starting in` small cyan label + number), AR-clouds2 (`Starting In` cyan + yellow `>2<`), ANIMATIONS C6 | `McmFx.java:215-232` (red/yellow/green bold number, `GO!` green), `BattleBoxGame.java:768`, `DodgeboltGame.java:384` | One shared countdown style: small cyan label, big number, no `GO!` (MCC shows none, ANIMATIONS C5). `AceRace/SPEC.md` s7 already says "no GO word" but uses the same `McmFx.countdown`. |
| 8 | **Build Mart `BUILD COMPLETED!` is a centre title**; in MCC it is a dark plate in the action-bar position, green `BUILD COMPLETED!` over the white build name, under the crosshair, plus teal burst and falling gold bars. | Build Mart | BM05 | `BuildMartGame.java:798` (`Title.title`) | Move to the action-bar slot (or `Callout`-style plate); keep the particles. |
| 9 | **Sidebar timing lines were dropped**: the core strips every game line labelled `Time`, `Time left`, `Map` (`McmHud.java:268`), so the red `Time left:`/pink `Next Shrink:`/`Select Hunter:` colour cues of the old-era HUD are gone, and phase lines inherit the same aqua label colour. MCC colours these per phase. | Parkour Tag, Skyblockle, Rocket Spleef, Grid Runners | PT1756 (red/pink phase line), SKB1712 (`Time left` red, `Next Shrink` magenta), RSRold-tnt (`TNT Time starts in` red) | `McmHud.java:266-271` | Keep the game's colour for phase/timer lines (allow a `phase` marker), or accept the top bar as the only timer and make sure #1 is fixed. |
| 10 | **Ace Race action bar shows `1th`, `2th`, `3th`.** | Ace Race | n/a (bug) | `RaceHud.java:33` (`place + "th"`; the ordinal helper at `:67` is unused here) | Use the existing ordinal helper. |
| 11 | **Per-player kill and score counters are absent.** MCC shows `0 ⚔ 0 ☠` (SB, BB), `0 ⛏ 3 ➶` (BM) top-right, and team heads/health top-left. | BB, BM, RSR, SB (future) | BB22106, BM05, SBborder | no equivalent anywhere | Needs pack glyphs plus a core per-player HUD slot; only worth it for BB/SB. |
| 12 | **Sands of Time shows a permanent `TIME LEFT` hard-cap bar and 4 sidebar hourglass lines**; MCC has no timer HUD during play (only `GAME STARTING IN` then `SAND TIMER STARTS: 00:16`, a physical gauge, coin pop-ups `+42 [coin]`). | SoT | SoTbar, ANIMATIONS G5a-G5c | `SandsOfTimeGame.java:186,360,368`, `:814-829`, titles `:345-357,413,443` | Use the two-stage start bar labels (#1); hide the hard-cap bar or label it. Sidebar lines are a documented design replacement for the missing 3D gauge (README), so keep. |
| 13 | **Survival Games sidebar has extra `Phase:` and `Border:` lines and a `Teams:` line**; MCC is `MAP`, `PLAYERS REMAINING: 27/40`, `GAME COINS (X3.0)`, rows. The phase now lives on the pill (top bar), so `Phase:` is redundant. Also the border alert is a `sendTitle` title instead of the red `BORDER SHRINKING!` plate. | SG | SGborder | `SurvivalGamesGame.java:1398-1409`, `:879-912` | Drop `Phase:`/`Border:`; add the red icon plate for the border (shared with SB/SKB). |
| 14 | **Round-complete / finish banners are titles, not MCC plates**: Grid Runners `Room Cleared!` fallback and `Course Complete!`, Parkour Warrior `FINISHED!`/`zone complete!`, TGTTOS ordinal title `1st / Whack!`, HITW `Knocked off!`/`Winner`. (Where coins are paid with a banner string the core Callout does draw MCC's `ROOM COMPLETED!` / `LAP COMPLETED!` box: `CoinFeedback.java:110-120`.) | GR, PW, Tgttos, HITW | GRroom (green `ROOM COMPLETED!` over the room name in a dark box), ANIMATIONS G3b/G6/G12 | `GridRunnersGame.java:560-606`, `ParkourWarriorGame.java:595-614`, `TgttosGame.java:1009`, `HoleInTheWallGame.java` | Route all objective/finish moments through `addObjectiveCoins(... banner ...)`; add `COURSE COMPLETED!` banner type. |
| 15 | **Placements/results**: MCC shows a full-width board (`MC CHAMPIONSHIP` / `<GAME> - GAME COINS:` / 10 ranked teams with 4 names and coins) after each game; ours is 3rd/2nd/1st titles. Also `BACK TO HUB IN: mm:ss` bar is missing. | all | SKB1712 (the board), ANIMATIONS C15/C17 | `McmFx.java:608-690` | One `McmFx.resultsBoard` text panel. Larger piece; list for later. |

---

## 2. Shared / core HUD issues (affect every game)

| Element | MCC | Ours (file:line) | Verdict | Fix |
|---|---|---|---|---|
| Sidebar title | `MCCP24 [7/8]: BATTLE BOX` (new) or `MC Championship 13` + `Game 1/8: Parkour Tag` on two lines (old) | `McmHud.java:162-167`: `<EVENT> [n/8]: <Game>` yellow/grey/white, one line, normal case | differs only in font/case: **intended** (owner: "default Minecraft font in normal case, like old MCC", `McmHud.java:64`) | none |
| `MAP:` | aqua label, white value, line 2 | `McmHud.java:172` | match | none |
| `ROUNDS [n/9]` with a tick per round | ticks `[✓] [✓] [/]` showing each round's placing (`[31st]`) [RSRpanel, SBborder, BB22106] | `McmHud.java:173,235-237`: `Round: 2/9` green | differs (no per-round ticks/placings) | optional: append `[✓]` pips per round |
| `PLAYERS REMAINING: 27/40` | green label | `McmHud.java:269-271` colours anything containing PLAYER/ALIVE/REMAINING/FINISHED/RACING green; games word it differently (`Alive`, `Players Alive`, `Finished`, `Racing`) | partial: colour right, wording per game | standardise the label per game |
| `GAME COINS (X2.5):` | cyan/yellow label, `(x2.5)` in yellow parens [BB21519] | `McmHud.java:186-188` | match | none |
| Coin rows | `1. [icon] Team ........ 1,694 [coin]`, top 4/5, viewer's neighbours, dotted leader, thousands separator `2,193` in SG frame | `McmHud.java:303-337`: leader + viewer's neighbours, dots, coin glyph. No thousands separator. | match (separator differs, [SGborder] shows `2,193`, [BB21519] shows `0`, [PT1756] `264`) | format with `,` above 999 |
| Footer `LIVE SCORES: MCC.LIVE` etc. | broadcast ad | not present | intended (ANIMATIONS C9 says do not replicate) | none |
| Own coins | MCCI personal score; event had `Your Coins` in old sidebar | `McmHud.java:197-198` `Your Coins: n [coin]` | match (old era) | none |
| Sidebar max lines | 15 | `McmHud.java:176` allows 6 game lines incl. Map/Rounds | ok | none |
| Boss bar | dark plate + fill, per-phase label (see top 15 #1, #5) | `McmHud.java:351-358`, core `MinecraftMondayPlugin.java:3892-3906` | differs | see #1 and #5 |
| Boss bar for non-pack players | n/a | falls back to a vanilla boss bar with sprites (`MinecraftMondayPlugin.java:3898-3903`) | extra (the pack is required, so low impact) | none |
| Tab list | none documented for events; MCCI shows icons + names | `McmHud.java:360-379`: header `<EVENT> / Game n/8: Game`, footer `Team / Coins / Players Online`, team icon + coloured name | extra, no MCC reference (`ANIMATIONS` has nothing on the tab list) | keep, **verify in game** that the icon glyph renders (it needs the `mcc:icon` font) |
| Chat | `[team icon] Name: message`, name in team colour [BB22106 chat] | `McmHud.java:381-386` | match | none |
| Kill feed / coin line | `[+3 ⛁] [☠] X was eliminated by Y` gold prefix; centre `ELIMINATION!` box with crossed swords | `CoinFeedback.java` + `Callout.java` implement the box (frames-based); `McmFx.eliminated` (`McmFx.java:547-568`) also broadcasts `☠ V was eliminated by K` in red/grey | match for the box; **possible double line** (core coin line + McmFx broadcast) | verify in game |
| `ELIMINATED` victim title / `TEAM ELIMINATED` | no victim title in MCC; chat + vanilla death screen; MCCI `Team eliminated` red over `Team 5th Place!` cyan | `McmFx.java:556-558,578-584` | differs (extra title for victim; missing placement subtitle) | drop the victim title, add `Team Nth Place!` |
| Countdown | `Starting in` (small, cyan) + big number, no `GO!` | `McmFx.java:215-254` | differs (top 15 #7) | restyle |
| Round card / `Round Over!` | red `Round Over!`, pink in Dodgebolt; `NEXT ROUND IN` top bar | per game (RSR/PT red, DB light purple, Tgttos yellow `Round over`) | partial | `NEXT ROUND IN` should be the top bar (top 15 #1) |
| Game start card | game logo card | `McmFx.titleCard` (`McmFx.java:95`) gold bold title + grey subtitle | differs (ANIMATIONS C1: needs logo art) | later |

---

## 3. Per-game tables

### Battle Box (`BattleBoxGame.java`)

| HUD element | MCC (evidence) | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar header | `MCCP24 [7/8]: BATTLE BOX` [BB22106] | core line, normal case | intended (font/case) | none |
| MAP | `MAP: SPLASH` [BB22106] | core `map` | match | none |
| ROUNDS | `ROUNDS [1/9]` + one tick per round [BB22106] | game line `Round n/9 \| <theme>` (`:1491`) has a `\|` so it goes through `segments()` and keeps the game's grey/yellow colours, not the green `Round:` row | differs | emit `Round n/9` alone; show the theme in MAP |
| Top bar | `GAME STARTING IN: 00:20`, then a `00:40` round clock [BB21519] | boss bar via `setTimer` (`:209,624,789,933`): `TIME LEFT: mm:ss` in every phase; counts up in an untimed fight | differs | label per phase (top 15 #1): `GAME STARTING IN`, `KIT SELECTION`, `ROUND` |
| Kill/death counter | `0 ⚔ 0 ☠` top-right | none | missing | see top 15 #11 |
| Team rosters/health top | present (MCCI BBA `bba_top_bar_timer_teams.png`) | none | missing | optional |
| Per-player matchup | not shown (MCC sidebar is global) | action bar `vs <opp> \| ⚔ n \| centre squares` (`:1510-1552`) | extra, **intended** (README: "The sidebar is global, so the per-player matchup is shown in the action bar") | none |
| Kit select | `Kit Selection: 00:08` bar (old HUD) | action bar `You: <kit> \| mate: kit` (`:1531-1541`) | intended extra | none |
| Round intro | 3 how-to pages, `Teleporting soon…` | chat description + `titleCard` (`:604-616`) | missing pages (ANIMATIONS C2) | later |
| Countdown | `Starting in 5…` | custom title `5..1 / Gates open soon` coloured (`:641`) | differs (top 15 #7) | restyle |
| Round result | `Round Over!` | `ROUND WON!/LOST/DRAW` (`:1031-1037`) | differs (extra, no MCC source) | accept or use `Round Over!` |
| Sidebar extras | none | matches list, `Top: name (n)` (`:1496-1503`) | extra | keep (document) |

### Bingo (`BingoGame.java`) - no MCC event game (MCCI only)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | none in archive | `Items \| Lines` column header + per-side rows (`:858-877`), `Unclaimed n/25` in lockout | intended (own design; `segments()` keeps colours) | none |
| Titles `FULL CARD!`, `BINGO!`, `GO!` | none | 15 direct `showTitle`/`sendActionBar` calls | extra, font path (top 15 #2) | route via McmFx |
| Board | map/card item (own) | n/a | intended | none |

### Build Mart (`BuildMartGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `MCCP24 [1/8]: BUILD MART` / `GAME COINS (X1.0)` rows; during selection `BUILD SLOTS: ↳ Empty Plot #1…` with `(x2 ★)` [BM05, notes bm-2 s7] | `Builds completed:` + per-team counts + `Gold in: mm:ss` (`:1363-1378`) | differs (no `BUILD SLOTS`; extra builds-completed ranking) | add per-team `BUILD SLOTS` lines |
| Top bar | `GAME STARTING IN: 00:46` gold bar, then timer pill `04:46` | core bar + `setTimer` (`:280,570`); gold-window boss bar (`:1264`) | partial (label, #1) | label |
| `BUILD COMPLETED!` | action-bar plate, green + white name [BM05] | `Title` centre (`:798`) | differs (top 15 #8) | action-bar plate |
| `GOLDEN BUILD!` | none documented | title (`:1216`) + chat | extra (own wording from MCC P25 wiki) | keep |
| Chat feed | `[+25 ⛁] [6th] Your team was 6th to complete Random Letters?` | `ordinal` helper exists (`:775`); chat via ctx | match (verify wording) | none |
| Counters top-right | `0 ⛏ 3 ➶` | none | missing | optional |
| Block Finder compass + action bar arrow | not in MCC | extra (README: "owner's idea, not in MCC") | intended | none |
| Fall title | none | `You fell!` (`:487`) | extra | keep |

### Decision Dome (`DomeSession.java` + core)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Vote bar | `VOTING CLOSES IN: 00:18` + game-icon row above [HoFdd] | yellow boss bar `GET READY TO VOTE...` (red last 5 s) (`:159`) | differs (label; no icon row) | label `VOTING CLOSES IN: mm:ss` |
| Sidebar | event name only + `1.-5.` top 5 coin rows + 3 ad lines [HoFdd] | lobby sidebar: `Team:`, `Players Online:`, coins rows, `Your Coins` (`McmHud.java:178-198`) | partly extra; MCC 2026 hub shows standings only | optional: drop `Team/Players Online` in the dome |
| Reveal | logo card + `Teleporting soon…` | title `<game>` + `Teleporting soon...` (ANIMATIONS C18) | differs (needs logo art) | later |
| Dome chat lines | `[icon] Decision Dome: <team> spawned a mega frog!` [HoFdd] | not checked (frog events are not implemented in our engine as far as this audit read) | **[unverified]** | see Check in game |

### Dodgebolt (`DodgeboltGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Top banner | red strip `MCC: <EVENT>: THE FINAL DUEL`, gold wings, 3 round-win pips per side, team heads, gold crown medallion [DBtop] | none at the top; sidebar rows `THE FINAL DUEL  Round n`, pips line, heads line (`:1054-1066`) | differs (top 15 #4) | strip in the top slot or action bar |
| Round timer | top-centre plate | core bar `TIME LEFT` (`:463-483`) | differs (#1, #5) | label |
| Countdown | cyan block letters `Starting in 3..2..1` | aqua bold number (`:460`) | differs (font/size, #7) | restyle |
| `GO!` | not shown | green `GO!` (`:451`) | extra | remove |
| `Round Over!` | huge pink + `NEXT ROUND IN: 00:17` bar (ANIMATIONS C7/G8) | light-purple `Round Over!` (`:572`) matches colour; `NEXT ROUND IN` is an action bar (`:471`) not a top bar | partial | move to top bar |
| Victory | gold crown + team name + `TAKE THE CROWN` banner [db frame `032901`] | `♛ <team> ♛` title (`:668`) | differs (no banner graphic) | later |
| Violet arrow glyph over holder | present (notes) | none (**[unverified]** if a particle marks the arrow holder) | **[unverified]** | check in game |
| Elimination title | none for victims | `ELIMINATED / Watch from the stands…` (`:764`) | extra | drop |

### Find the Button (`FindTheButtonGame.java`) - not an MCC game

| HUD element | Ours | Verdict |
|---|---|---|
| Sidebar `Round n/5`, `Map:`, `Found n/N`, `#1 #2 #3` finder list (`:652-666`) | own design, formatted by the core like other games | intended / no reference; the finder rows (`#1 Name`) hit top 15 #3 formatting risk |
| `Find the button!` action bar, `FOUND IT!` title, hint action bar (`:241-340`) | own design | intended |
| Timer | core bar `TIME LEFT` per round | differs only by #1 |

### Foot Race (`FootRaceGame.java`) - not in archive

| HUD element | Ours | Verdict | Fix |
|---|---|---|---|
| Sidebar top-5 rows `1. Name L1 20%` and `Finished n/N` (`:633-657`) | self-made ranking rows | mangled by `gameLine` (top 15 #3) | structured rows |
| 11 direct title/action-bar calls | | font mismatch (top 15 #2) | route via McmFx |
| `Laps: / Checkpoints: 6 per lap` pre-race info (`:281`) | own | intended |

### Grid Runners (`GridRunnersGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | old: `Rooms Completed: (x2.0)` rows `3/8` per team [grid_runners/gr-1 notes]; new MCC 32: standard layout | `Rooms cleared (of 8)` + `<Team>: 3/8` rows (`:525-542`) then the core's coin block | differs (header wording `Rooms Completed`); coin block extra | rename header `Rooms Completed` |
| Room complete | green `ROOM COMPLETED!` over the room name in a dark plate, gold runner icon [GRroom] | `addObjectiveCoins(..."ROOM COMPLETED!"...)` -> core Callout `ROOM` (`:560`); fallback `Room Cleared!` title only when no coins (`:562`) | match (box) / fallback differs | **verify** the Callout in game |
| Current room / time block | old MCC 25: `Current Room: <name>`, `Time: MM:SS` | action bar `<room> \| progress \| hint in Ns` (`:502-518`) | partial | keep (action bar is the per-player slot) |
| Course complete | `COURSE COMPLETED` | `Course Complete!` title (`:606`) | differs (plate) | add banner type |
| Countdown | `Starting in` | yellow number + `Get ready...` (`:406`), `GO!` (`:426`) | differs (#7) | restyle |
| Pre-game top bar | `Game begins: 01:23` | core `TIME LEFT` | differs (#1) | label |

### Hole in the Wall (`HoleInTheWallGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `ROUNDS [1/3]`, `PLAYERS REMAINING: 40/40`, `WALLS: EASY / 50%` (CTW) or `DIFFICULTY: VERY EASY` (AZ), `GAME COINS (x2.5)` [HITW0315, notes hitw-1 s2] | `Difficulty <name>`, `Wall speed x b/s`, `Walls at once n`, `Alive n/N`, `Walls survived n`, `Platform wxw` (`:1151-1163`); core cuts to 6 lines | differs (no colon so `gameLine` splits by colour; `Alive` not `PLAYERS REMAINING`; 4 extra lines) | `Difficulty: X`, `Players Remaining: a/N`, drop the extras to chat/action bar |
| Wall warnings | red rounded-square banner `PLATFORM SHRINKING!`, `WALL SPEED INCREASED!`, `WALL DIFFICULTY INCREASED!`, `Wall Type Appearing` (ANIMATIONS G1) | subtitle text `The platform is shrinking!` + chat; `New Wall Type appearing:` subtitle; action bar for incoming wall (README) | differs (no plate) | plate (shared with SB/SG border plate) |
| Round end | `Round Over!` + `NEXT ROUND IN`; MCCI recap | `Knocked off!`, `Winner` titles | differs | `Round Over!` red |
| Overdrive | none | `OVERDRIVE` title | extra, documented in README | keep |

### Parkour Tag (`ParkourTagGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `Round: 2/9`, then one phase line: `Select Hunter: 00:08` (pink) / `Match starts:` / `Time left:` (red) / `Next Round:` (pink); `Game Coins (x1.0)` 4 rows; `Runners alive:` + one row per team with `●●●` [PT1756, PT1810] | `Round: n/9`, then a phase line (`:1371-1376`), `Runners alive:` then `TeamA ●●● \| TeamB ●●●` rows (`:1378-1384`) | structure match; colours differ (all aqua after core recolour; `Time left` dropped by core, top 15 #9); rows are packed two teams per line with `\|` and no team icon | keep phase colours; one team per row with icon |
| Top bar | none in MCC for PT (timer is in the sidebar) | core bar `TIME LEFT` also shown (`setTimer` `:730-785`) in every phase, even `Select Hunter` | extra (wrong label during select/prep) | label or hide bar for PT |
| Countdown | `Starting in` white/cyan small + number [PT1810] | `Starting in` white + `§f§l<n>` (`:766`) | match | none |
| Round card | `Round n:` over `TeamA vs TeamB` ~2 s | present (ANIMATIONS G14 `:836`) | match | none |
| `Tagged!` / `Hunted!` / `Survivor!` / `Round Over!` | yellow / yellow / green / red centre titles | present with the same colours (ANIMATIONS G14) | match | route via McmFx for the font (#2) |
| Chat | `X is going to hunt the opposing team this round. They can hunt 3 more times.` | **[unverified]** | check wording in game |
| Spectator vignette / glow outline / `20 ♥` | present | glow packets for the runner vision only; no vignette | missing (ANIMATIONS C13) | later |

### Parkour Warrior (`ParkourWarriorGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `Time left`, `Game Coins: (x1.0)`, team ranks, `Your Coins` (original); current MCC has medals/stages | `COINS` header + top-3 players with `✔/✖` + `Challenges left n/15` + `Finished n/N` (`:886-903`) | **intended** (SPEC_v2 owner-approved: README s HUD "MEDALS OBTAINED top 3, finished count"); but rows `1. name 12` are mangled (top 15 #3) and the header differs from README ("MEDALS OBTAINED") | check in game; fix label/rows |
| Own boss bar `TIME LEFT m:ss` + medal row | MCC Dojo shows a two-line counter + run timer above the hotbar (pw-2 notes s1.5) | own per-player boss bar (README HUD) | **intended** (SPEC_v2) | none |
| Checkpoint feedback | gold action bar `Spawn point updated` + `+1 [medal]` popup | green action bar `Spawn point updated` (`:736`), `<zone> zone complete!` subtitle | differs (green vs gold; no medal popup) | gold; popup via Callout `OBJECTIVE` |
| Fall | red chat `You fell. Returning to last checkpoint.` | **[unverified]** wording (README quotes "You fell! Returning to last checkpoint...") | check | match MCC text |
| Finish | `COURSE COMPLETED! HARD ENDING` banner | `FINISHED!` + `<ending> ending` title (`:614,752`) | differs | banner |
| Overtime | n/a (ours) | `OVERTIME` title + red bar | intended | none |

### Race (`RaceGame.java`) - elytra/boat races split from TGTTOS

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Whole HUD | same MCC TGTTOS HUD (copied from `TgttosGame`), no Race of its own in MCC | identical to TGTTOS (`:2074-2091`) | see TGTTOS; additionally `Finished`/`First:`/`Top:` extras | none |
| Finish | crossing a gate (new design, owner) | titles via McmFx | intended | none |

### Rocket Spleef (`RocketSpleefGame.java`)

| HUD element | MCC (old era, since ours follows old MCC per README) | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `MC Championship 13` / `Game 6/8: Rocket Spleef` / `Map` / `Round: 1/3` / `TNT Time starts in: 00:01` (red) / `Game Coins` / `Players Alive: 38/40` / `Teams Alive: 10/10` / `Your kills: 0` [RSRold-tnt] | `Round: n/3`, `Map:`, `TNT Time starts in:`/`Time left:` red or `Game begins:`/`Next Round:`, `Players Alive` (`:733-756`) | mostly match; **missing** `Teams Alive`, `Your kills`; colours recoloured by core | add the two lines |
| Top bar | `TNT Time starts in 1s` boss bar for the last 10 s [RSRold-tnt] | none; a chat line `10 seconds until TNT time starts!` (`:418`) | missing | boss-bar title for the warning |
| Reload | action bar `Reloading (n/3): ██████` + `✦ Reloaded! (3/3) ✦` [RSRold-reload] | XP level + XP bar (`:472-492`) | **differs, missing** (top 15 #6) | action bar |
| `Dropping in` + number | cyan `Dropping in`, count from 10 | aqua `Dropping in` + `> n <` subtitle (`:409`) | match | none |
| `TNT Time!` | title at 2:00 | red bold `TNT Time!` (`:462`) | match | none |
| `Round Over!` | red | red bold (`:714`) | match | none |
| `Next Round: 00:09` | sidebar 10 s | sidebar `Next Round: 00:%02d` (`:751`) | match | none |
| New-era HUD (`ROUNDS [2/3] [31st]`, `PLAYERS REMAINING`, plate timer `03:58` [RSRpanel, `hud_timer.jpg`]) | present in MCC 31 | not implemented | differs only if the owner wants the new layout | decide era |

### Sands of Time (`SandsOfTimeGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Start bars | `GAME STARTING IN: 01:21` then `SAND TIMER STARTS: 00:16` [SoTbar] | `<n>` + `GO!` titles (`:345-357`) and a seal timer title (`:413`) | differs (top 15 #1, #7) | two-stage labels |
| Timer during play | none (physical gauge only) | hard-cap bar `TIME LEFT` (`:186,360,368`) | extra | hide or label |
| Sidebar | `Your Coins`, `Team Coins`, `Banked Team Coins` (sot-1 notes) | hourglass time + banked coins per side (`:814-829`), `+n more sides` | **intended** (README: replaces the 3D gauge) but line format is unusual for `gameLine` (**check**) | none |
| Coin pop-ups | `+42 [coin]` below crosshair, bracketed second gain | action bar `+N coins (carrying N)` (`:554`) | differs | Callout-style popup |
| Key/vault toasts | `1x Golden Vault Key`, `Cyan Coyotes opened a vault!` | titles/subtitles (`:663-675`) | differs/partial | later |
| Timer ticks | titles at 10 s intervals (`:443`) | | differs (ANIMATIONS G5b) | action bar/sound only |

### Skyblockle (`SkyBlockleGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `Time left: 10:56` (red), `Next Shrink: 01:55` (magenta), `Game Eggs: (x1.0)` 4 rows, `Players Alive: 38/40`, `Teams Alive: 10/10`, `Your kills: 0` [SKB1712] | `Next Shrink:`/`LAST STAND:`, blank, `Players Alive`, `Teams Alive`, `Border:`, `PvP:`, `Top kills:` (`:543-571`); core adds `GAME COINS` | partial: lines follow the research; missing `Your kills` (we show top kills), extra `Border`/`PvP`; `Time left` dropped by core; label `Game Coins` not `Game Eggs`; colours lost | restore colours, `Your kills: n`; consider `Game Eggs` label (SKB scoring is eggs) |
| Border message | red panel + white arrow `The border is shrinking!` | red `Border shrinking` subtitle (`:432-437`), dragon growl | differs (plate) | shared border plate |
| Team eliminated | red `Team eliminated` over cyan `Team 5th Place!` | `McmFx.teamEliminated` (`:682`) | differs | add placement subtitle |
| `Game begins: 00:26` pre-game | present | core `TIME LEFT` | differs (#1) | label |
| Countdown | giant cyan `Starting in` | `McmFx.countdown` | differs (#7) | restyle |
| `PvP is now ON`, `LAST STAND` titles | n/a (ours, documented in SPEC) | titles | intended | none |

### Sky Battle - NOT BUILT as a game (only map view plugin; v1 shelved)

Reference for when it is built (all [frame] unless stated): sidebar `MCC: AZ [4/6]: SKY BATTLE`, `MAP: BLIZZARD`, `ROUNDS [2/3]` with `[37th]` ticks, `PLAYERS REMAINING: 37/40`, `GAME COINS (X2.0):` 4 rows, footer [SBborder]; top-centre round timer `03:30`; top-left own team heads + `VS` + enemy team icons with health bars; top-right `2 ⚔` kill counter; red-square `BORDER SHRINKING!` plate; chat `[+4] X didn't want to live in the same world as Y`; `[+1 ◆]` pickup popup centre; hotbar. The shelved v1 (`_shelved/SkyBattle_v1`) and the Sky Battle section of `FEEDBACK_1.md` are the only prior HUD work.

### Survival Games (`SurvivalGamesGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Top pill | `GRACE PERIOD`, `NEXT SHRINK`, `SHRINKING: 00:28`, `FINAL SHRINK`, `LAST STAND`, `OVERTIME!` [SGborder] | `setTimer` + `setTimerLabel` with exactly these labels (`:928-967`) | **match** (the only game that does this; relies on reflection on the core method, `:957`) | none; but the dark plate is missing (#5) |
| Sidebar | `MCC: FS [8/8]: SURVIVAL GAMES`, `MAP:`, `PLAYERS REMAINING: 27/40`, `GAME COINS (X3.0)` rows [SGborder] | `Map:`, `Phase:`, `Players Remaining:`, `Teams:`, `Border: Nm` (`:1398-1409`) | extra `Phase`/`Border`/`Teams` (top 15 #13) | drop |
| Border alert | red-square plate `BORDER SHRINKING!` + red striped screen edge + chat `[!] The border will start shrinking in 30 seconds.` | `sendTitle` `BORDER SHRINKING!`/`FINAL SHRINK!` (`:879-893`) | differs (plate, overlay) | shared plate |
| `OVERTIME!` | banner | `OVERTIME!` title (`:912`) (but game hard-stops; AUDIT.md s1) | partial | per AUDIT |
| Countdown | `GAME STARTING IN` bar | `sendTitle <n>` + `Prepare for Survival Games!` (`:981`) | differs (#7); bar present | restyle |
| Kill coins | `ELIMINATION!` box | `addKillCoins` (`:1430`) | match via core | none |
| Core Blitz SG (`sg`, built into the core) | | core sidebar `Phase:/Border:/Players remaining:` (`MinecraftMondayPlugin.java:3924-3931`) | extra, same issue | drop `Phase:` |

Note: `SurvivalGames/AUDIT.md` s1 point 4 ("HUD is text-only, boss bar always TIME LEFT") predates the `setTimerLabel` fix; the label part is now done.

### TGTTOS (`TgttosGame.java`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | `Round n/6`, `Map:`, `Game Coins`, `Players Finished: n/40` (notes tg-1 s HUD) | `Round n/6`, `Map:`, `Finished: a/N`, phase line, `First:`/`Top:` (`:1764-1781`) | partial: `Finished` should be `Players Finished`; `First:`/`Top:`/phase lines are extra | rename; drop extras |
| Timer | green bar `Time left 01:29` draining | core `TIME LEFT` text, no fill (#1, #5) | differs | bar art + label |
| Countdown | large beige `Chaos begins in` + orange number on its own line | `McmFx.countdown(... "Chaos begins in...")` (`:404,1673`) with red/yellow/green number | differs (#7); wording right | restyle |
| Round over | scoreboard 2-3 s after last finisher: `Round 1: <map>`, 40 placements, `Team Bonuses` | `Round over` yellow title (`:515`) | differs | results board |
| Finish | `You whacked X, finishing in 1st Place!` chat `[+300]`; `Round Victory!/1st Place` | ordinal title + `Whack! <time>` (`:1009`) | differs (ANIMATIONS G3b) | chat line + title wording |
| Karma HUD | none in MCC | hidden when karma is off | intended (README) | none |
| Per-player placements | n/a | action bar (`:1760`) | intended (README: "per-player placements live in the action bar") | none |
| Context tooltip bottom-right `LADDER - Stuck to a honey block` | present | none | missing | optional |

### Ace Race (`AceRace/.../RaceHud.java`, `world/WorldRace.java`) - reference gap

| HUD element | MCC (weak: fan recreation + `AceRace/SPEC.md` s7 `[MCC]` tags) | Ours | Verdict | Fix |
|---|---|---|---|---|
| Countdown | cyan `Starting In` + yellow `>2<` number, `You are in 1st place` small white text [AR-clouds2 01] | `McmFx.countdown` coloured number + `GO!` | differs; SPEC s7 itself says "no GO word" | restyle/remove GO |
| Position | `You are in 1st place` (white, small, above the hotbar) [AR-clouds2 05b] | action bar `Lap a/b \| CP c/d \| 4th` with a **`th` bug** (`RaceHud.java:33`) | differs + **bug** | use ordinal |
| Sidebar | `LAP [n/N]` slots, `PLAYERS REMAINING`, `CHECKPOINT n/N`, standings with signed gaps (SPEC s7) | `ACE RACE`, `Map`, `Lap n/N`, `Checkpoint a/b`, `Players a/b`, `Time` (`RaceHud.java:15-24`); WorldRace `Map/Laps/Finished/Racing` (`:650-657`) | differs from SPEC (no standings/gaps; `Time` duplicates the bar) | per SPEC |
| Titles | only `Lap 3/3`, `Game Over!` | `LAP n/N`, `MISSED CHECKPOINT n` titles (`WorldRace.java:239-257`) | extra `MISSED CHECKPOINT` | action bar instead |
| Lap banner | `LAP COMPLETED!` flag box (COIN_FEEDBACK) | Callout `LAP` exists in core for `addObjectiveCoins` | **verify** it is called | check |
| Memory note: "Clouds 2 is the bar" | forced route, readable pads | n/a (map, not HUD) | n/a | none |

### Lobby / hub (core, `McmHud.java:178-198`, `plugin-src/com/mcm/lobby/`)

| HUD element | MCC | Ours | Verdict | Fix |
|---|---|---|---|---|
| Sidebar | 2026: event name + top-5 team rows + 3 ad lines [HoFdd]; 2020: `Players n/40`, `Your team`, `Event Coins` | `Team: <icon> <name>`, `Players Online: n`, `Event Coins:` + rows, `Your Coins` | partial: follows the 2020 shape + the new rows | keep |
| Top bar | event name | boss bar with the event name (`McmHud.bossBar`, lobby) | match | none |
| Arrival title `BLOCK SHOWDOWN / Welcome to the MCC hub!` | not documented in MCC (ANIMATIONS C21) | own | extra | keep or drop |
| Standing statues | Hall of Fame statues with floating text (hall_of_fame notes) | `HubStandings` (another agent is editing it now) | out of scope here | none |

---

## 4. Documented intentional choices (not counted as mismatches)

- **Sidebar font and case:** default Minecraft font, normal case ("owner: ... like old MCC", `McmHud.hud`, `McmHud.java:64`; also ANIMATIONS section 0). MCC's new HUD is all-caps pixel font.
- **No footer ads** (`LIVE SCORES`, `PLAY.MCCISLAND.NET`, `MERCH`): ANIMATIONS C9.
- **Battle Box:** per-player matchup and centre count are in the action bar because the sidebar is global (`BattleBox/README.md`); kit-select action bar; top-fighter line.
- **Parkour Warrior:** own per-player boss bar, medal row, idle action bar, overtime (`SPEC_v2.md`, owner-approved).
- **Build Mart:** Block Finder compass and action bar arrow ("owner's idea, not in MCC"); `GOLDEN BUILD!` title from the MCC P25 gold-build rule.
- **TGTTOS / Race:** karma HUD hidden (owner), per-player placements in the action bar; Race has no chicken HUD.
- **HITW:** `OVERDRIVE`, no player pushing (owner).
- **Sands of Time:** hourglass sidebar replaces the unbuilt 3D gauge.
- **Skyblockle:** PvP/LAST STAND titles per its SPEC.
- **Ace Race:** results/podium/splits marked `[ORIGINAL]` in SPEC s7.
- **Bingo, Find the Button, Foot Race:** our own games; no MCC HUD.
- **Pack hides boss-bar sprites** is a *research simplification* ("MCC shows only the bar's title"), not an owner decision; the frames show the plate and fill (top 15 #5).

---

## 5. Check in game (cannot be settled from code or frames)

1. **Title/action-bar font per game.** Run one game that uses `McmFx` (Battle Box) and one that uses direct Adventure calls (Bingo, HITW, SoT) with the pack loaded and compare: is the pixel font (`mcc:hud`) applied to titles in the first and not the second? Also check that `mcc:hud` renders lowercase titles acceptably (the sidebar bypasses it for exactly that reason, `McmHud.java:64`).
2. **Mangled sidebar rows** (top 15 #3): in Foot Race, Parkour Warrior, Build Mart, Grid Runners, Sands of Time, Dodgebolt, Find the Button, read the exact sidebar text. Expected defect: `1.: Name ...`, game colours replaced by aqua, `|` lines left raw.
3. **Boss bar phases:** in a TGTTOS or HITW pre-round, is the bar `TIME LEFT: 00:10`? In Parkour Tag select/prep, is the bar showing at all (MCC has none)? In SoT, does a permanent bar sit above the play area?
4. **Sidebar line budget:** in HITW and Skyblockle count the lines; confirm which game lines the 6-line cap (`McmHud.java:176`) hides and that the coin block and `Your Coins` still fit in 15 lines with the viewer's neighbours.
5. **Callout banners:** kill (`ELIMINATION!`) in Battle Box/Dodgebolt/RSR/Survival, `ROOM COMPLETED!` in Grid Runners, `LAP COMPLETED!` in Ace Race: are they drawn, centred, with team icon, and not doubled by the chat line from `McmFx.eliminated` (`McmFx.java:547-561`)?
6. **Tab list:** do the `mcc:icon` team glyphs render in the tab header/footer and names (`McmHud.java:360-379`)?
7. **Dodgebolt arrow-holder marker** and **Decision Dome** events (mega frog chat lines) were not inspected in code; check whether they exist.
8. **Parkour Tag chat strings** (`is going to hunt the opposing team... can hunt N more times`) and **Parkour Warrior fall text** (`You fell. Returning to last checkpoint.`): check wording against the MCC strings in this audit.
9. **Spectator HUD** in each game (`SpectatorGuard` games): the MCC spectator keeps the live sidebar; check ours does after elimination.

---

## 6. Suggested fix order (by value per effort)

1. Phase labels on the top bar (#1): one core overload plus a one-line change in each game.
2. Route direct title/action-bar calls through `McmFx` (#2) after check 1.
3. `RaceHud` ordinal (#10): one line.
4. Core `gameLine`: keep game colours/colon-less rows (#3, #9) after check 2.
5. Rocket Spleef reload action bar and TNT warning bar (#6).
6. Dodgebolt top strip (#4), Build Mart action-bar plate (#8), Survival Games sidebar trim (#13).
7. Shared countdown restyle (#7), boss-bar plate/fill art (#5), border/warning plate (shared by SG, SKB, HITW, future SB).
8. Results board, kill counters, round ticks (#11, #15).

---

## 7. Applied 2026-11-29

This is the fix pass of 2026-11-29. It changes the HUD only: coins and scoring are unchanged. The verdicts come from bots on a private copy of the server (port 25573), driven by the script `scratchpad/bot-harness/hudcap.js`. The bots report the pack as loaded and log every boss bar, title, subtitle and action bar, plus a sidebar snapshot every 5 s. The before and after logs are `hud_before.txt`, `hud_after.txt`, `hud_after2.txt` and `hud_after3.txt` in that folder (after2 = final core with the `": "` and rank-row fixes; after3 = the final Parkour Warrior and Sands of Time jars).

**Deploy order.** The game jars below call new core API: `setTimer(s, t, label)`, `McmFx.title(Player, Title)`, `McmFx.actionBar(Player, Component)`, `McmFx.countdownTitle`, `ctx.showObjectiveBanner` and `McmGame.currentMapTitle()`. The new core must go live first, or at the same time. The plate, strip and fill glyphs are in the new `mcc:bar` font, which ships in `resourcepack/dist/BlockShowdownPack_pvp.zip`, SHA-1 `7524d04fb0e1256cbbd5b5bf6470fc50bb8e4009` (2026-11-30 build; it also gives every bow and arrow the Dodgebolt art, see below). Until that pack is live, the top bar shows missing-glyph boxes.

**Pack, Dodgebolt look everywhere (owner 2026-11-30).** `overlay_pvp.py` now also writes the Dodgebolt art to the vanilla paths: `textures/item/bow.png` and `bow_pulling_0/1/2.png` (event-bow palette), `textures/item/arrow.png` (violet bolt) and `textures/entity/projectiles/arrow.png` (violet bolt in flight, same sheet as `spectral_arrow.png`). The CMD 7301/7302/7303 overrides stay. Why the bow looked vanilla: the `models/item/bow.json` CMD chain itself is correct for 1.21.1 clients (the last matching override wins, and the pulling states are covered), but 1.21.4+ clients joining through ViaVersion ignore `models/item` overrides and only read `assets/minecraft/items/*.json`. The pack has no `items/bow.json`, so they saw the vanilla bow. With the vanilla textures replaced, that no longer matters for the bow. `items/spectral_arrow.json` was added so the bolt and holder (CMD 7302/7303) also work on 1.21.4+. The script is now idempotent: the live zip had been replaced by an earlier build of this overlay, and the glyph step now drops its own old providers before adding them again.

### Shared / core

| # | Item | Status | What / why |
|---|---|---|---|
| 1 | Top-bar phase labels | **fixed** | New `McmGameContext.setTimer(sec, total, label)` with the constants `GAME_STARTING_IN`, `ROUND_STARTS_IN`, `NEXT_ROUND_IN`, `TIME_LEFT` and `BACK_TO_HUB_IN`. `setTimerLabel("", false)` now hides the bar (Sands of Time uses it). Every game I own now sets a label for each phase (per-game table below). |
| 5 | Timer plate and fill | **fixed** | `McmFx.topBar` puts a dark translucent plate behind `LABEL: 00:20` and a 1 px fill line along the plate's bottom edge. The line drains with the time: yellow before a game or round, green during play, red for the last 10 s. The label is white and the time yellow, in the pixel font (BB21519, SoTbar, HoFdd). All of it is drawn with `mcc:bar` font glyphs inside the boss bar name: plate, strip, line and exact-width spaces, added by `overlay_pvp.py`. The total width equals the plate, so vanilla centring still works. The vanilla fallback bar for players without the pack also uses a white label and yellow time now. |
| 2 | Title and action-bar font | **fixed** | New `McmFx.title(Player, Title)` and `McmFx.actionBar(Player, Component)` apply `mcc:hud`. Direct `showTitle`/`sendActionBar`/`sendTitle` calls now go through them in Bingo, Foot Race, Meltdown, Parkour Tag, HITW, Rocket Spleef, Sands of Time, Grid Runners (`Msg`), Build Mart and Decision Dome. The spectator-guard notices stay plain. |
| 3 / 9 | `gameLine` row mangling and colours | **fixed** | These lines now keep the game's own colours instead of being split into a fake `Label:`: ranked rows (`1. Alice L1 20%`, `#1 Name`), lines with three or more colour runs (`■ vs ■`, pips), and lines whose only colon sits inside a value (`Hud1 ⌛1:57 0c`). A label now needs `": "` after it. A label the game coloured itself keeps that colour (red `TNT Time starts in`, team-coloured team rows). Grey or white labels still become aqua, or green for player counts. `Time`, `Time left` and `Map` lines are still dropped, because the labelled top bar is now the timer, as in new-era MCC. Coin rows get thousands separators (`2,193`). |
| 7 | Countdown style | **fixed** | `McmFx.countdown` and the new `McmFx.countdownTitle(players, label, n)` show an aqua `Starting in` title over a small `> n <`. A game's own label is kept (TGTTOS `Chaos begins in`). The red/yellow/green numbers and the `GO!` title are gone (PT1810, AR-clouds2, ANIMATIONS C5); the release sound stays. Games with their own countdown loop call `countdownTitle`. |
| 8 / 14 | Objective box without coins | **added** | `ctx.showObjectiveBanner(uuid, banner, line2)` draws the core's objective box without paying anything. Build Mart's `BUILD COMPLETED!` uses it. |
| - | Victim `ELIMINATED` title, `Team Nth Place!`, results board, round ticks, kill counters | **left** | Not in this pass (#11, #15, core table). |
| - | `Phase:` and `Border:` lines of the core's built-in Blitz SG | **left** | Built-in game, not in this pass. |

### Per game (my plugins)

| Game | Status | What changed / what is left |
|---|---|---|
| Ace Race | fixed | The `1th/2th/3th` bug now uses the ordinal helper (`RaceHud`). The `ACE RACE` and `Time` sidebar lines are gone, and `Players` reads `Players Remaining`. The RaceGame countdown uses `countdownTitle`. Left: the SPEC s7 standings and gaps, and the `MISSED CHECKPOINT` title. |
| Battle Box | fixed | Top-bar labels: `GAME STARTING IN`, `KIT SELECTION`, `TIME LEFT` (`ROUND TIME` when the round is untimed), `NEXT ROUND IN` (`BACK TO HUB IN` after the last round). The sidebar shows `Round n/N` on its own row; the theme is already the MAP row. The gates countdown uses `countdownTitle`. Left: kill counter, how-to pages, `ROUND WON!` titles. |
| Bingo | fixed | Font routing. Top bar: `PREPARING THE WORLD...` (label only), then `GAME STARTING IN`, then `TIME LEFT`. Shared countdown and no `GO!`; the "click your card" hint is now an action bar. |
| Build Mart | fixed | `GAME STARTING IN` now counts down the pregame, then `TIME LEFT`. Shared countdown and no `GO!`. `BUILD COMPLETED!` is now the core objective box over the build name (BM05); the golden build keeps its title. The gold-window bar now uses a white label and yellow time. Left: per-team `BUILD SLOTS` (the sidebar is global) and the counters at the top right. |
| Decision Dome | fixed | The vote bar already said `VOTING CLOSES IN`; it now uses a white label and yellow time, and the vote title uses the HUD font. Left: the icon row above the bar. |
| Dodgebolt | fixed | Now has MCC's red top strip (DBtop). Boss bar 1 is `<EVENT>: THE FINAL DUEL` in yellow on a red `mcc:bar` strip. Boss bar 2 holds each side's player pips (team colour, dark grey once out), the round pips (`db_pip_won`/`db_pip_empty`, filled from the outside in) and `db_crown` in the middle. The core timer is re-shown underneath, matching `NEXT ROUND IN: 00:17` under the banner in frame 032733. The bots confirmed the order: banner, then pips, then timer. The sidebar keeps `Round n/N`; the pips and heads rows only appear when someone lacks the pack. `NEXT ROUND IN` moved from the action bar to the top bar. Shared countdown, no `GO!`, no `ELIMINATED` title for the victim. Left: gold wings art, victory banner. |
| Find the Button | fixed | During the intro the top bar shows label-only `ROUND n/N` (it used to freeze on `TIME LEFT`), then `TIME LEFT` during the search. The `#1 Name` rows keep their colours (core fix). |
| Foot Race | fixed | Font routing. `GAME STARTING IN` and `TIME LEFT`. Shared countdown and no `GO!`. `Finished` reads `Players Finished`. The rank rows keep their colours (core fix). |
| Grid Runners | fixed | Font routing (through `Msg`). `GAME STARTING IN` now counts down, then `TIME LEFT`. Shared countdown and no `GO!`. The header reads `Rooms Completed:` and the finish title `COURSE COMPLETED!`. Left: a box graphic for the course finish. |
| Hole in the Wall | fixed | Sidebar: `Round n/N`, `Difficulty: X`, `Players Remaining: a/N`. Speed, walls at once and platform size are no longer listed (titles and chat announce them). The countdown now shows `GAME STARTING IN` or `ROUND STARTS IN` counting down, instead of a frozen `TIME LEFT: 05:00`. Then `TIME LEFT`, then `OVERDRIVE`, and between rounds a red `Round Over!` with `NEXT ROUND IN`. Shared countdown, no `GO!`, font routing. Left: the red warning boxes (G1). |
| Meltdown | fixed | Font routing. `GAME STARTING IN` and `TIME LEFT`. Shared countdown and no `GO!`. |
| Parkour Warrior | fixed (2026-11-30, freed by its audit agent) | Owner decision: the sidebar keeps only the core header, the map title and the shared Game Coins block. The own `COINS` top-3 list (drawn as `1.: name 42`), `Challenges left` and `Finished` rows are gone ("it shows coins and then shows coins again"). The player's own progress is a persistent action bar, `Your Coins: 1,234 \| Challenges Left: 15/24` (coins shown with the event multiplier, as on the sidebar). `Spawn point updated` (now gold, as in MCC) takes over for 2.5 s, then the progress line returns. The map line shows the title (`MCC 6 Replica (full)`) instead of the id, through the new core hook `McmGame.currentMapTitle()`; the feedback log keeps the id. Top bar: `PREPARING THE COURSE...` (label only), then `GAME STARTING IN` counting down (it showed `TIME LEFT: 10:00`), then `TIME LEFT`. Both finish titles are now the core `COURSE COMPLETED!` box (`HARD ENDING`, `Entire course`). Left: the empty own boss bar under the core timer (only titled in overtime; SPEC_v2), the medal popup, and the MCC fall wording. |
| Parkour Tag | fixed | Top-bar labels: `GAME STARTING IN`, `SELECT HUNTER`, `MATCH STARTS IN`, `TIME LEFT`, `NEXT ROUND IN`. The bar stays because the core drops `Time left` from the sidebar. Font routing for titles and action bars. The countdown already matched PT1810. Left: one team per row with its icon; the rows are `|` lines and keep their colours. |
| Rocket Spleef | fixed | Added MCC's reload action bar, `Reloading (2/3): ██████░░░░` (fill red, then yellow, then green), and `✦ Reloaded! (3/3) ✦`; the XP display stays. Top bar: `GAME STARTING IN` or `ROUND STARTS IN`, then `TNT TIME STARTS IN` while the TNT clock runs (RSRold-tnt), then `TIME LEFT`, then `NEXT ROUND IN`. Added `Teams Alive: a/N`. Font routing. Left: `Your kills` (the game's sidebar lines are the same for everyone). |
| Sands of Time | fixed | Top bar: `GAME STARTING IN`, then `SAND TIMER STARTS` during the 20 s grace, then no top bar while the hourglass runs (SoTbar, G5a). The 60/30/10 s seal titles stay. The hourglass warnings at 30 and 10 s are action bars instead of titles (G5b). Shared countdown, no `GO!`, font routing. The hourglass sidebar rows no longer break at the colon in `1:57`. The per-team `Nc` banked-coins column is gone from those rows (owner rule 2026-11-30: no game coin list above the shared Game Coins block); banked coins stay on the action bar. |
| TGTTOS | fixed | `GAME STARTING IN` or `ROUND STARTS IN`, then `TIME LEFT`. The sidebar says `Players Finished`; the `Starting in`, `First:` and `Top:` lines are gone. The yellow `Round over` title is now a red `Round Over!`. Left: results board, finish chat wording. |

### Race and Sky Battle (applied 2026-11-30)

Bots on a private copy (port 25574, 2 bots, fast mode); logs `hudrs_before.txt` and `hudrs_after.txt` in `scratchpad/bot-harness`.

| Game | Status | What changed / what is left |
|---|---|---|
| Race (Ace-style `race` plugin, `RaceGame.java`) | fixed | Top bar: `GAME STARTING IN` in round 1, `ROUND STARTS IN` later, `TIME LEFT` during the race. Sidebar: `Players Finished: a/N`; the `Starting in`, `First:` and `Top:` lines are gone (`Time skip!` stays). Round-end title is a red `Round Over!`. `currentMapTitle()` returns the map display name. Titles and action bars were already on `McmFx`; the countdown is `McmFx.countdown`, which calls `countdownTitle`. After capture: `GAME STARTING IN: 00:15`, `Chaos begins in` over `> 3 <`, `TIME LEFT: 05:00`, sidebar `Players Finished: 0/2`. Left: ROUND_OVER/`NEXT ROUND IN` top bar between rounds was not captured. |
| Sky Battle (`skyblockle` plugin) | fixed | Top bar `GAME STARTING IN` (preparing and countdown), then `TIME LEFT`. `Next Shrink:` is light purple. `Border:` and `PvP:` sidebar lines are gone (PvP start and border warnings stay as titles). `currentMapTitle()` is `Sky Battle`. After capture: sidebar `Map: Sky Battle`, `Next Shrink: 6:00`, `Players Alive`, `Teams Alive`, `Top kills`; countdown `Starting in` over `> 10 <` .. `> 1 <`; bar `TIME LEFT: 17:49`. Left: the `GAME STARTING IN` bar shows the full game time (18:00) frozen during prep/countdown rather than the countdown seconds; the red `Border shrinking` box is not built. |

### Owned by other agents (not edited): exact fixes to apply

- **Survival Games** (`SurvivalGamesGame.java`):
  - (a) In `updateSidebar()` (~1445-1453), delete the `Phase:`, `Teams:` and `Border:` lines. The top bar already shows the phase, and MCC's sidebar is `MAP`, `PLAYERS REMAINING` and the coins.
  - (b) Change every `p.sendTitle(` (~908, 922, 941, 1010, 1316) to `McmFx.title(p, ` with the same arguments.
  - (c) Countdown (~1010): call `McmFx.countdownTitle(ctx.participants(), "Starting in", phaseSecondsLeft)` once per second instead of the gold number with `Prepare for Survival Games!`.
  - (d) The reflective `setTimerLabel` call can become `ctx.setTimer(s, total, label)` (core 3.7).
- **Race** (`RaceGame.java`), the same fixes as TGTTOS:
  - `ctx.setTimer(..., round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN)` at ~340/424/1981, and `McmGameContext.TIME_LEFT` at ~516/2000.
  - Sidebar (~2085-2095): `Players Finished: `, and drop the PRE `Starting in` line and the `First:`/`Top:` lines.
  - ~537: `"§c§lRound Over!"`.
- **Skyblockle** (`SkyBlockleGame.java`, being converted to Sky Battle):
  - `setTimer` with `GAME_STARTING_IN` at 183/303 and `TIME_LEFT` at 373.
  - `Next Shrink:` in `ChatColor.LIGHT_PURPLE` (SKB1712 magenta); the core now keeps a label colour the game sets.
  - Drop `Border:`/`PvP:`, or keep them as SPEC extras.
  - `Border shrinking` (~418): red box later (the shared warning box is not built yet).
- **Parkour Tag map files:** nothing needed.

### Section 5 checks, results

1. **Font:** settled. I rendered the live pack's hud.ttf, and it has lowercase letters, so routed titles stay readable. The after capture shows `@hud` on every routed title. A look on a real client is still recommended.
2. **Mangled rows:** confirmed in the before capture (`1.: Hud1 L1 0%`, `■: vs ■`, `Hud1 ⌛1: 57 0c`, `Hud1: ○ ○ ○ ♛`, Grid Runners `Rooms cleared: (of 8)`). The after2 capture shows them fixed.
3. **Boss bar phases:** confirmed in the before capture. Every game showed `TIME LEFT` in every phase; HITW's pre-round bar froze at `05:00` and Build Mart showed `TIME LEFT` through the pregame. After: per-phase labels, see the tables above.
4-9. Not re-checked in this pass. The bots cannot render, so the plate, strip and line positions are still unchecked on a real client. Plate: ascent 10, height 14. Line: ascent -3.
