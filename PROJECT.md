# How this project works

One page to get your bearings. Last checked 2026-12-12. Older notes, such as `HANDOFF.md`, describe earlier stages and may be out of date; where they disagree, this page and the code win.

## What it is
- This repository folder **is the Minecraft server**: Paper 1.21.1 on Java 21, port **25580**, max 60 players.
- It runs **Block Showdown**, an MCC-style championship: teams play about 10 games picked in the Decision Dome, then the top 2 teams play Dodgebolt.
- It also has the older **Minecraft Monday** events (sg, parkour, dropper, tntrun, ...) behind the lobby compass.
- Public results and ELO site: **glenaven.com**. It's served from this repo on GitHub (`jtaomas/minecraftchampionships`, branch `main`).
- The owner sometimes runs the same server on a **friend's PC**. That copy only has what was committed and pushed (pulled there), plus the jars actually copied to it.

## Where things live
| What | Where |
|---|---|
| Core plugin source (teams, coins, HUD, lobby, championship flow, results) | `plugin-src/com/mcm/`; build project in `plugin-build/` |
| Game plugin source | `game-plugins/<Game>/` (one Maven project each) |
| Live jars | `plugins/*.jar` |
| Jars waiting for the next restart | `plugins/update/` (Paper swaps them in at startup) |
| Live config of a game | `plugins/<JarName>/config.yml`, e.g. `plugins/McmSkyBattleMcc/config.yml` |
| Core config (playlist, hidden games, multipliers, results) | `plugins/MinecraftMondayCore/config.yml` |
| Teams on the server | `plugins/MinecraftMondayCore/teams.yml` |
| Championship results | `plugins/MinecraftMondayCore/results/` (`mccN.json`, `index.html`, `next.txt`) |
| Coin values and every balance decision | `game-plugins/COINS.md` |
| Worlds | `mcc_*` folders at the repo root (one per game), `mcc_lobby` = hub |

### Games (game id: plugin, config folder)
| Game | id | Plugin |
|---|---|---|
| To Get To The Other Side | `tgttos` | Tgttos / McmTgttos |
| Race (boats, elytra, Terrasuit Force) | `race` | Race / McmRace |
| Survival Games (Pixar, Winter Wonderland, Imaginaerum) | `hungergames` | SurvivalGames / McmSurvivalGames |
| Rocket Spleef | `rocketspleef` | RocketSpleef / McmRocketSpleef |
| Parkour Warrior | `parkourwarrior` | ParkourWarrior / McmParkourWarrior |
| Hole in the Wall | `hitw` | HoleInTheWall / McmHoleInTheWall |
| Bingo but Fast | `bingo` | Bingo / McmBingo |
| Battle Box | `battlebox` | BattleBox / McmBattleBox |
| Ace Race | `acerace` | AceRace / McmAceRace |
| Build Mart | `buildmart` | BuildMart / McmBuildMart |
| Sky Battle (Blizzard, Coral, Metro) | `mccskybattle` | SkyBattleMcc / McmSkyBattleMcc; the map shapes are in SkyBattle / McmSkyBattle |
| Dodgebolt (finale, no coins) | `dodgebolt` | Dodgebolt / McmDodgebolt |
| Decision Dome (game vote) | `decisiondome` | DecisionDome / McmDecisionDome |

**Installed but hidden** (`hidden-games` in core config): Parkour Tag, Meltdown, Sky Blockle, Sands of Time, Wizard Battle, Grid Runners. These are owner decisions; don't re-enable them without asking.

## Build, stage, restart
- **Build a game:** `cd game-plugins/<Game> && JAVA_HOME='C:\Users\LeonS\Desktop\java' /c/Users/LeonS/Desktop/java-tools/maven/bin/mvn.cmd -q -B -o package`. The jar lands in `target/`.
- **Build the core:** the same command in `plugin-build/`. It also bundles the results page template (`plugin-src/results/page.html`).
- **Stage:** copy the jar into `plugins/update/` under the same file name as the live jar. Never stage a plugin that isn't already installed.
- **Restart:**
  1. Stop the server (Ctrl-C in its terminal).
  2. Wait for `All dimensions are saved` in `logs/latest.log`.
  3. Run `start-mcm-server.bat` from the repo root (memory `-Xms4G -Xmx10G`).
  4. Wait for `Done (`.
- **Before restarting:** ask first if players are online.
- **Config changes:** core config is read only at startup, and `/mcm fast`, team locks and similar actions rewrite it, so stop the server before editing it by hand. Bingo, Race and Hole in the Wall reread their config every game. Sky Battle applies `/sbm reload` from the next game. Everything else needs a restart.
- **Join address** (this PC): `118.102.80.214:25580`.

## Championship day
1. **Teams:** players pick them on glenaven.com/elo.html, stored in Supabase project `ystogmijufplflrmmcny`, table `teams`, with the event number in `settings`. Load them with `/mcm team import`, then `/mcm team import confirm`. See `tools/mcc_teams/README.md`.
2. **Coin boosts:** `/mcm boost <team> <x>`, e.g. `/mcm boost pink 1.5`. Individual leaderboards always use raw coins, without boost or ELO nerf.
3. **Start:** `/mcm start mcc`. `mcc-championship-games` (currently 10) sets the number of games. The multiplier per game slot is in `coins.event-multiplier`.
4. **During the event:** the core saves `results/in_progress.json` after every game. If a server dies mid-event, that file holds everything up to the last finished game. Don't start a new championship until it has been copied off.
5. **After the champion:** the core writes `results/mccN.json` and `index.html` itself. With `results.auto-publish: true` it also commits and pushes them, so glenaven.com updates. Then:
   - Rebuild ELO: `python tools/mcc_elo/elo.py`.
   - Rebuild the page: `python tools/mcc_results/build_page.py plugins/MinecraftMondayCore/results plugins/MinecraftMondayCore/results/index.html`.
   - Commit both and push.
   - Republish `index.html` to the "MCC Results" artifact.
6. **Next event:** move the team builder to the next MCC by setting `settings.event` in Supabase. Set `results/next.txt` to the next number if needed.

## Rules the owner has set
- Commit specific paths only, never everything. Never force-push. The repo is public: no secrets, no third-party research images.
- Don't commit the uncommitted world/region files or the items listed in `AGENTS.md`.
- Every MCC game pays official MCC coins as the base, then owner balance passes (see `COINS.md`). Record each balance change both in the config comment (`# owner <date> ...`) and in `COINS.md`.
- glenaven.com results changes go live without asking.
- Feedback from players in-game arrives through `/pfb`: `tools/live_pfb/watch.sh` watches it, and `plugins/MinecraftMondayCore/feedback/` holds the messages.

## Other references
- `AGENTS.md`: agent rules and the research-pack scope note.
- `game-plugins/PIPELINE.md`, `LESSONS.md`, `BRIEF.md`: how games are researched, specced and built; the plugin API.
- `game-plugins/<Game>/README.md`, `SPEC*.md`, `FEEDBACK_*.md`: per game.
- `tools/mcc_results/README.md`, `tools/mcc_elo/README.md`, `tools/mcc_teams/README.md`: the results site, ELO and team builder.
