# Tasks: MCC Practice Network — V1

Plan: `tasks/plan.md`. Spec: `spec/capability-map.md`.
Build a plugin: `cd game-plugins/<P> && JAVA_HOME='C:\Users\LeonS\Desktop\java' /c/Users/LeonS/Desktop/java-tools/maven/bin/mvn.cmd -q -B -o package`
Build the core: the same command in `plugin-build/`.

## Phase 1: Network foundation

## Task 1: NetworkLink plugin with server switching
**Description:** A new Paper plugin `game-plugins/NetworkLink` (jar `McmNetworkLink.jar`). `/hub`, `/mcc` and `/smp` send the
player to that server through the `BungeeCord` plugin-message channel (`Connect`). Server names come from `config.yml`
(`servers: {hub: hub, mcc: mcc, smp: smp}`); `this-server` stops a server sending players to itself.
**Acceptance criteria:**
- [ ] `/hub`, `/mcc` and `/smp` send a Connect message for the configured target; running the command for the current server says "You're already here."
- [ ] Commands can be turned off per server in config (e.g. no `/mcc` on SMP if wanted)
- [ ] No dependency beyond the Paper API already in the local Maven repo
**Verification:**
- [ ] Build succeeds (offline Maven)
- [ ] Manual check in Task 3
**Dependencies:** None
**Files likely touched:** `game-plugins/NetworkLink/pom.xml`, `.../NetworkLinkPlugin.java`, `src/main/resources/plugin.yml`, `config.yml`
**Estimated scope:** S

## Task 2: practice-network skeleton
**Description:** `practice-network/` with `velocity/velocity.toml` (online-mode true, modern forwarding, servers hub/mcc/smp
on 127.0.0.1:30066-30068, try = [hub]), `hub/`, `mcc/` and `smp/` folders each holding `server.properties`
(online-mode=false, server-ip=127.0.0.1, own port) and a `config/paper-global.yml` fragment that enables Velocity, plus `start.bat` per server
and `start-all.bat`. `start-all.bat` runs `setup.ps1` on first start: it downloads Paper 1.21.1 and Velocity (PaperMC API), copies the worlds (`world` → hub, `mcc_*` and `mcc_lobby` → mcc) and the
jars (core and game jars → mcc, NetworkLink → all three), and writes a random `forwarding.secret` into Velocity and all three Paper configs.
**Acceptance criteria:**
- [ ] On a fresh clone, double-clicking `start-all.bat` is the only step: it downloads, sets up and starts everything
- [ ] Ops on all three servers: aFein, Vortorix, skibertum
- [ ] No secret, world or jar is committed under `practice-network/` (`.gitignore`)
- [ ] The tournament root folder (`server.properties`, `plugins/`, worlds) is never modified by the script
**Verification:**
- [ ] Run `setup.ps1` into the scratch folder; check the tree and that the configs share one secret
**Dependencies:** Task 1
**Files likely touched:** `practice-network/velocity/velocity.toml`, `practice-network/{hub,mcc,smp}/server.properties`, `practice-network/setup.ps1`, `practice-network/start-all.bat`, `practice-network/.gitignore`
**Estimated scope:** M

## Task 3: Local end-to-end run
**Description:** Start Velocity and the three servers from the setup output on this PC (the tournament server stays off or
on 25580), join `localhost:25565`, walk through the switching.
**Acceptance criteria:**
- [ ] Joining puts you in the hub world
- [ ] `/mcc` then `/hub`, and `/smp` then `/hub`, work with no kick or error
- [ ] Logs on all four show no forwarding or auth errors
**Verification:**
- [ ] Manual join (owner or me) plus a log check
**Dependencies:** Tasks 1, 2. Optional: run by the owner or friend, not on this PC
**Files likely touched:** none (fixes go back into Tasks 1-2 files)
**Estimated scope:** XS

## Checkpoint A: after Tasks 1-3
- [ ] Builds clean; switching works end-to-end; the tournament server is unaffected; owner review

## Phase 2: Hub and SMP

## Task 4: Hub = Minecraft Monday lobby
**Description:** NetworkLink `hub-mode: true` on the hub server. Players spawn at the MM lobby spawn in adventure mode
with no damage, hunger, building or item drops. Slot 1 holds a compass that opens a picker (MCC Practice, SMP), showing each
server's player count via the `PlayerCount` request.
**Acceptance criteria:**
- [ ] A new player lands at the MM lobby spawn with the compass, and can't break or place blocks or take damage
- [ ] The picker sends you to MCC Practice or SMP; counts update
- [ ] Note which MM lobby features (e.g. lobby parkour) don't work without the core, for a later task
**Verification:**
- [ ] Build; manual join on the local network
**Dependencies:** Checkpoint A
**Files likely touched:** `game-plugins/NetworkLink/.../HubMode.java`, `.../ServerPicker.java`, `config.yml`, `practice-network/hub/plugins/McmNetworkLink/config.yml`
**Estimated scope:** M

## Task 5: SMP vanilla world
**Description:** The SMP server is plain Paper survival (new world, normal difficulty, no game plugins) with only
NetworkLink for `/hub`.
**Acceptance criteria:**
- [ ] `/smp` lands you in a fresh survival world; inventory and progress are kept between visits
- [ ] `/hub` works from SMP; nothing else is changed from vanilla
**Verification:**
- [ ] Manual: build a block, `/hub`, `/smp`, block still there
**Dependencies:** Checkpoint A
**Files likely touched:** `practice-network/smp/server.properties`, `practice-network/smp/plugins/McmNetworkLink/config.yml`
**Estimated scope:** XS

## Phase 3: MCC Practice mode

## Task 6: Core `mode: practice` switch
**Description:** New core config key `mode` (`tournament` default). In practice: no championship start, Decision Dome,
results files, team-switch lock or MCC event standings; players spawn in the MCC hub island; NetworkLink provides `/hub`.
**Acceptance criteria:**
- [ ] `mode: practice`: `/mcm start mcc` (championship) is refused, and no `results/mccN.json` is written after any game
- [ ] `mode: tournament` (and a missing key) behaves exactly as today
- [ ] The current mode is shown in `/mcm status`
**Verification:**
- [ ] Core build; start the local mcc server in each mode
**Dependencies:** Checkpoint A
**Files likely touched:** `plugin-src/com/mcm/MinecraftMondayPlugin.java`, `plugin-src/com/mcm/ChampionshipResults.java`, `plugins/MinecraftMondayCore/config.yml` (default key), `practice-network/mcc/plugins/MinecraftMondayCore/config.yml`
**Estimated scope:** M

## Task 7: Auto teams for practice
**Description:** Owner 2026-12-13: players pick their own team. The practice lobby has a team picker (the existing team
menu, unlocked) and switching is free between games. A player with no team gets a free colour on join, so a lone player can
always start.
**Acceptance criteria:**
- [ ] Anyone can open the team picker in the practice lobby and switch teams between games
- [ ] A teamless player is given a free team on join; ten teams max
**Verification:**
- [ ] Core build; join with one and then two accounts
**Dependencies:** Task 6
**Files likely touched:** `plugin-src/com/mcm/MinecraftMondayPlugin.java`, `plugin-src/com/mcm/TeamScoring.java`
**Estimated scope:** S

## Task 8: Anyone can start a game, 1+ players
**Description:** In practice, the MCC hub compass game list is open to everyone. Picking a game opens a 30-second join
window: chat prompt plus a clickable [Join], and the person who picked it is in automatically. The game starts with whoever
joined; everyone else stays in the lobby. Only one game runs at a time; the list shows "In progress" meanwhile.
**Acceptance criteria:**
- [ ] A lone player can pick and start any listed game
- [ ] Battle Box and Dodgebolt with only one team in the join list don't start: "Requires 2 teams to start"
- [ ] Players who didn't join aren't teleported into the game
- [ ] When the game ends, its players return to the practice lobby
**Verification:**
- [ ] Core build; local test with one and two accounts
**Dependencies:** Tasks 6, 7
**Files likely touched:** `plugin-src/com/mcm/MinecraftMondayPlugin.java`, `plugin-src/com/mcm/lobby/HubManager.java`
**Estimated scope:** M

## Task 9: One-player audit of every MCC game
**Description:** On the local practice server, play each of the 12 games alone (and with 2 players on two teams):
TGTTOS, Race, Survival Games, Rocket Spleef, Parkour Warrior, HITW, Bingo, Battle Box, Ace Race, Build Mart, Sky Battle,
Dodgebolt. Record in `practice-network/AUDIT.md`: starts or not, ends correctly or not, the blocker and its file.
**Acceptance criteria:**
- [ ] Every game has a line: works / broken (why) / needs two teams
**Verification:**
- [ ] AUDIT.md reviewed by the owner
**Dependencies:** Task 8
**Files likely touched:** `practice-network/AUDIT.md`
**Estimated scope:** S

## Task 10: Fixes from the audit
**Description:** One sub-task per broken game, each a min-player or win-condition guard behind `ctx` practice info, so
tournament behaviour is unchanged. Games that need two teams stay listed and refuse to start with "Requires 2 teams to start" (owner 2026-12-13).
**Acceptance criteria:**
- [ ] Every game marked broken in AUDIT.md is fixed or hidden, with the reason written down
**Verification:**
- [ ] Build each changed plugin; re-run its audit line
**Dependencies:** Task 9
**Files likely touched:** one game plugin per sub-task (≤3 files each)
**Estimated scope:** S each

## Checkpoint B: after Tasks 6-10
- [ ] Solo and two-player runs of every listed game finish cleanly
- [ ] The tournament server in `mode: tournament` still starts a championship, runs the Dome and writes results (dry run with a test playlist)
- [ ] Owner review

## Phase 4: Practice stats

## Task 11: Personal bests and /stats
**Description:** The core stores per-player practice records in `plugins/MinecraftMondayCore/practice-stats.yml` (practice
mode only): games played and won per game, plus game-provided bests (Ace Race best lap and time, TGTTOS and Race best round
times, HITW walls, kills). A new `ctx.practiceRecord(uuid, key, value, lowerIsBetter)` API is called by those games. `/stats [player]`
prints them. A "New personal best!" chat line appears when a best improves.
**Acceptance criteria:**
- [ ] Bests survive a restart; tournament mode never writes the file
- [ ] `/stats` shows the player's own records
**Verification:**
- [ ] Core and game builds; set a lap, restart, `/stats`
**Dependencies:** Checkpoint B
**Files likely touched:** `plugin-src/com/mcm/PracticeStats.java` (new), `plugin-src/com/mcm/api/McmGameContext.java`, `MinecraftMondayPlugin.java`, `AceRace/.../WorldRace.java`, `Tgttos/.../TgttosGame.java`
**Estimated scope:** M

## Task 12: Practice leaderboards
**Description:** Text-display leaderboards in the MCC practice lobby: the top 10 per headline stat (e.g. fastest Ace Race lap per
map, most wins per game), refreshed after each game.
**Acceptance criteria:**
- [ ] Boards show at fixed lobby spots and update within a few seconds of a game ending
**Verification:**
- [ ] Manual check after a game
**Dependencies:** Task 11
**Files likely touched:** `plugin-src/com/mcm/PracticeBoards.java` (new), `MinecraftMondayPlugin.java`, practice config
**Estimated scope:** S

## Phase 5: Hand-over

## Task 13: Friend's PC guide
**Description:** `practice-network/README.md`: requirements (Java 21, 32 GB), Velocity download, `setup.ps1`, port-forward
25565, `start-all.bat`, an `update.ps1` (git pull, re-copy jars, restart), autostart via a Windows scheduled task, disabling
sleep, and a nightly SMP world backup with 7 kept.
**Acceptance criteria:**
- [ ] Following only the README on a clean folder gives a working network
- [ ] `update.ps1` updates jars without touching the worlds or the SMP
**Verification:**
- [ ] Dry run into a new folder on this PC
**Dependencies:** Checkpoint B (Phase 4 optional)
**Files likely touched:** `practice-network/README.md`, `practice-network/update.ps1`, `practice-network/backup-smp.ps1`
**Estimated scope:** S

## Checkpoint C
- [ ] Clean install from the README works; owner approves hand-over
