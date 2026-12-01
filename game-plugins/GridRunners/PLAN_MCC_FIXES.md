# Plan: make `gridrunners15` play like real MCC Grid Runners

Status: PLAN ONLY (nothing implemented). Reads: `GR15_VS_MCC.md`, `SPEC_MCC.md`, `COINS.md`, `Mcc15Game/Course/Lane/Listener.java`, the classic `GridRunnersGame` (team-pool code to reuse), `McmGameContext` (core API).
Tags: **MUST** = core MCC feel, **NICE** = polish. Package: `com.mcm.games.gridrunners` under `game-plugins/GridRunners/src/main/java/`. Files below are relative to that package unless a path is given.

## 0. Findings the implementer must know first

1. **Briefing key.** The core looks tips up by `game id` lower-cased (`MinecraftMondayPlugin.briefingTips`). Our game id is `gridrunners15`, but both `briefings.yml` files only have a stale `gridrunners:` block (old home-made game). So today the game has NO briefing. Add a `gridrunners15:` block (task 12); delete the stale `gridrunners:` block.
2. **Core API already there** (`plugin-src/com/mcm/api/McmGameContext.java`): `setTimer(sec,total,label)` + constants `TIME_LEFT`, `setSidebarLines`, `setSidebarFooter(Function<UUID,List<String>>)` (per-player lines under the coin block; use it for CURRENT ROOM / ROOM TIME), `addTeamCoins`, `teamShare(pool, n)`, `addCoins`, `addObjectiveCoins(uuid, coins, banner, reason)`, `showObjectiveBanner(uuid, banner, line2)` (banner, no payment), `teamCoinFactor` (core already applies the short-team bonus; never multiply again). `McmCoins.placementOrLast(int[], place)` and `McmCoins.linear(first, step, place, min)` exist (used in `GridRunnersGame.roomCompleted/laneFinished`, lines ~560-610: copy that pay pattern).
3. **Lane geometry (current):** lane k = lane 0 shifted `k * 128` in z (`Mcc15Course.LANE_DZ`). Lane-0 centre z = 4256. Room spans along +x: Beasts x 2160-2191, Painting 2192-2223, Cake 2224-2255, sprint hall from 2256, finish line box x 2300-2340. Doors (`DOOR_X`) 2159, 2191, 2223, 2255 (1 wide in x, 3 high y 64-66, 2 deep z 4255-4256). Floor top y 64. `LANE_BOX` = x 2078-2342, y 40-100, z 4232-4292. Lane k+1 box starts at z 4360 (gap 4293-4359 of lane k's slot is unused, presumably void).
4. Everything is driven by ONE global `room` + `roomTick` today (`Mcc15Game.tick/nextRoom/sweepStragglers/skipRound`). This must be replaced by per-lane state. Biggest refactor; do task 1 first and keep the game compiling after each task.

## Task order
1 per-lane state machine | 2 room clear conditions for the 3 existing rooms | 3 damage immunity | 4 12:00 clock + DNF + end | 5 team-pool scoring | 6 HUD | 7 feedback (chat/title/sound) | 8 annex build (code-placed world geometry) | 9 five new rooms | 10 start/countdown/flow polish | 11 edge cases | 12 briefing | 13 docs/COINS | 14 verification checklist.

---

## Task 1 (MUST): per-team progression

**Files:** `Mcc15Lane.java`, `Mcc15Game.java` (`tick`, `playerTick`, `laneTick`, `go`, `nextRoom`, `sweepStragglers`, `finish`, `allFinished`, `skipRound`, `skipWait`, `enterArea`), `Mcc15Course.java`.

**Stage model.** Add to `Mcc15Course`:
```
static final int[] ORDER = {ROOM_BEASTS, ROOM_PAINT, ROOM_CAKE, ROOM_TARGETS, ROOM_BRIDGE, ROOM_CLIMB, ROOM_CODE, ROOM_DIGITS}; // 8 challenge rooms, fixed order for everyone (MCC: same order for all teams)
static final int ROOM_SPRINT = 9;  // renumber: 0 start, 1..8 = ORDER[i-1] "stage", 9 sprint
```
Use **stage numbers 0..9** as the lane's progress (stage 0 = start pens, 1..8 challenge rooms in ORDER, 9 = sprint). Physical rooms: stages 1-3 = existing rooms (Beasts, Painting, Cake), stages 4-8 = annex rooms (task 8/9), 9 = existing sprint hall. Keep `ROOM_TITLE/ROOM_TEXT` arrays extended to 10 entries, and add `ROOM_SPAWN[stage]` for every stage (stage 4 spawn is in the annex, stage 9 = old `ROOM_SPAWN[4]`).

**`Mcc15Lane` new fields:** `int stage` (0 until GO), `int enterTick` (game tick the team entered the current stage; -1 = nobody yet), `int[] clearTick = new int[10]`, `int[] roomTicks = new int[10]` (duration per stage), `boolean finished, dnf`, `int finishTick`, `int place` (course place), `boolean rewardPaid`. Per-room objects (the existing `mobs/waves/painting/eggs...`) stay on the lane; new per-room state classes live in task 9.

**Game clock:** `int gameTick` (replaces `roomTickTotal`) increments in `tick()` while RUNNING. Remove global `room`, `roomTick`, `sweepStragglers()`, `nextRoom()`, `stragglerSeconds`, `roomSeconds`, `sprintSeconds`. (Delete config keys; see config block below.)

**Flow per lane:**
- `go()`: for every lane set `stage = 1`, open door 0 for all lanes at once (the start gate is the only simultaneous event; cages/glass gates open + TNT launch stay as is), `enterTick = -1`.
- `playerTick`: area a = `Mcc15Course.areaAtX(x)` for physical rooms; the annex uses its own box test (task 8). If the player is inside the physical region of the lane's current `stage` and `lane.enterTick < 0` -> `lane.enterTick = gameTick` (room time starts when the first teammate enters the room, MCC "ROOM TIME" resets per room) and run `enterArea` (kit, title) for that player. Players entering later also get `enterArea` once (`d.area` bookkeeping stays per player, now `d.area = stage index`).
- Players may not skip ahead: doors are closed (iron/netherite blocks) until that lane clears the previous stage, so no code needed except the annex transit (task 8).
- `clearStage(Mcc15Lane l)` (new, called by the room code when its objective is met; idempotent via `l.stageClearing` guard):
  1. `l.roomTicks[l.stage] = gameTick - max(l.enterTick, 0)`; `l.clearTick[stage] = gameTick`.
  2. Record placement list: `roomFinish[stage]` = list of (laneIndex, ticks) appended (used for provisional place and final pay, task 5).
  3. Feedback (task 7).
  4. Remove that room's entities (mobs, animals, dropped items) for this lane only; clear every member's inventory/kit of the room.
  5. `stage++`, `enterTick = -1`. Open the exit: for physical door `setDoor(l, doorIndexOf(stage-1), true)`; for the transit stages use teleport (task 8). Prepare the next room's state for this lane (`placePainting`, `startCakeRoom`, annex `setup`) here, not at game start, so every lane's rooms start fresh when that team arrives.
  6. If the new stage is 9 (sprint) set sprint spawn; if finish line crossed later -> `finishLane`.
- Per-lane `laneTick(l)` switch on `l.stage`: only run that lane's current room logic (beast waves, wheat growth, egg spawn, annex room ticks). Remove the `room ==` global checks in `laneTick`, `playerTick`, `paintHit`, `deposit`, `breakCane`, `breakWheat`, `Mcc15Listener.onInteract` (`g.room() == ROOM_PAINT` -> `g.stageOf(lane) == ROOM_PAINT`). Add `int stageOf(Mcc15Lane)` and `boolean inStage(Player, int)` helpers.
- **No straggler teleports.** Players who fall behind just walk; the door stays open for their team. Remove `d.area` clamping `Math.min(areaAtX, room)`: use `min(areaAtX, lane.stage)`.
- `finishLane`: sprint finish detection stays (`FINISH` box). MCC: finishing the course ends the team's run. Make it TEAM based: the first member to cross completes the course for the whole team (MCC course time = whole team? Source says "course time = whole run" and finish arch; real MCC requires all players? unknown). **Decision (default): the team finishes when ALL online non-spectator members have crossed** (`mcc15.finish.require-all: true`; false = first member). Crossers become spectators (existing `SpectatorGuard.makeSpectator`) and see their lane overview.
- `/mcm skip` (`skipRound`): admin clears the current stage of every lane that is in a room (call `clearStage` for each lane, no reward difference) and ends the sprint of every lane (finish at current tick). `skipWait` unchanged.

**Config (new defaults, `mcc15:` block of `src/main/resources/config.yml` AND `plugins/McmGridRunners/config.yml`, which must be edited by hand):**
```
mcc15:
  game-seconds: 720          # MCC: 12:00 limit
  intro-seconds: 10
  finish:
    require-all: true
  rooms:
    beasts-waves: 3          # waves to clear the Beasts room (5 mobs per wave)
    paintings: 2             # paintings to finish in the Painting room (one per wall)
    cakes: 2                 # cakes to bake
  # removed: room-seconds, sprint-seconds, straggler-seconds
```
Clamp on load (`Math.max`). Keep unknown old keys harmless.

**Verify:** start a 2-team test (`/mcm fast on` allowed); clear Beasts as team A while team B idles: only A's door 1 opens, B's stays shut; log line `[GR15] lane 0 cleared stage 1 (Defeat the Beasts) in 00:31 (tick 1260)`; B never gets teleported.

---

## Task 2 (MUST): clear conditions for the existing 3 rooms

All three used to end by timer; now they end by objective. Log `[GR15] lane N stage S cleared` in `clearStage`.
- **Beasts** (`beastTick`): spawn wave 1 when the team enters (`enterTick` set). Each time `l.mobs` is empty after a wave, `l.waves++`; when `l.waves >= beasts-waves` and mobs empty -> `clearStage`. Remove the endless wave loop and the per-wave coin payout (`d.waves`, `cWave`). Action bar text (task 6): "Defeat all monsters to continue" (MCC wording) with `n/N` waves. Mob kills still run `onKill` but pay nothing (task 5).
- **Painting** (`paintHit`): when a wall is completed do NOT call `placePainting` again. Count `l.paintingsDone++` per completed wall; wall stays completed; clear when `paintingsDone >= paintings`. Both walls are placed at stage entry (`placePainting(l,0/1)` as now).
- **Cake** (`bake`): `l.cakesBaked++` in `bake`; clear when `>= cakes`. After clear remove animals and items of that lane's `CAKE_ROOM_BOX` (code in old `nextRoom` for prev == CAKE).
- Remove `Mcc15Listener.onDamage` respawn logic and `respawnInRoom` (task 3).

**Verify:** each room: complete only the objective, check the door opens and `clearStage` log fires exactly once; kill extra mobs after the last wave -> no second clear.

---

## Task 3 (MUST): damage immunity

**File:** `Mcc15Listener.onDamage`. MCC players are damage-immune in Grid Runners (except Mob Golf / Temple of BOOM, neither used). Replace the `fight` logic: for any participant victim: `e.setCancelled(true)` for ALL causes (mobs, fall, fire, projectiles, void is handled by the existing y<45 / box teleport in `playerTick`). Keep: players cannot hurt players, `Interaction/Chicken/Cow` cancelled. Mobs still can be damaged by players. Beasts mobs still target players (knockback is OK; if the cancelled hit shows a damage flash it is fine). Remove `respawnInRoom`, the RESISTANCE effect and the "Ouch" title. In `preparePlayer`/`enterArea` keep the iron armour (cosmetic) but no health restore needed (leave `setHealth` once). `setInvulnerable(true)` on the player is NOT used (would block knockback tests and attribute games); the event cancel is enough.
Void/off-lane fall: teleport to `roomSpawn(world, lane.stage, l.index)` with no damage and a short action bar "Back in the room!" (no penalty besides time, as in MCC).

**Verify:** stand in Beasts room with mobs hitting you: health stays 20.0 (`/data get entity`), `[GR15]` no death.

---

## Task 4 (MUST): 12:00 game clock, DNF, end conditions

**File:** `Mcc15Game.java` (`go`, `tick`, `endGame`, `finishLane`), new `Mcc15Lane.finishTick`.
- `go()`: `gameLeft = gameSeconds * 20` (fast-test: `FastTest.secs` not applied, use real value but allow `/mcm fast on` to cut intro only). Top bar: `ctx.setTimer(secondsLeft, gameSeconds, McmGameContext.TIME_LEFT)` every second in `tick()` (replace the old ROOM ENDS IN timer calls).
- End when **gameTick >= gameSeconds*20** or **every lane that has any online non-spectator member has `finished`** or participants empty. Reason strings: "Time is up" / "Every team finished the course".
- Lanes not finished at the end are `dnf = true` (they keep their completed-room coins, no course coins; shown as `DNF` in chat/summary).
- Course placement: `l.place = ++finishedCount` at `finishLane` (arrival order = course time order, since all start together). `finishTick` -> course time `mm:ss`. Broadcast MCC-style: `<team> have completed the course in 08:41 in [2nd] place` and per-player title "COURSE COMPLETED" (use `ctx.showObjectiveBanner(uuid,"COURSE COMPLETED!", "2nd place")`).
- `endGame`: before the 5s ending delay, compute the scoring (task 5), then broadcast the course-time table (best first, then DNF with rooms cleared `x/8`), e.g. `1. §aRed §7 08:41   2. §bBlue §7 09:30   ...  §cDNF Green §7 (6/8 rooms)`. Hand coins out before `ctx.finish`.
- Winner for `ctx.setEventWinner` is not needed (not Dodgebolt). The core ranks by coins.

**Config:** `mcc15.game-seconds: 720`.

**Verify:** `game-seconds: 60` test run: at 1:00 log `[GR15] time up, 1 DNF`; sidebar/chat shows DNF.

---

## Task 5 (MUST): team-pool scoring

**Files:** `Mcc15Game.java` (`award`, `onKill`, `flushPaint`, `deposit`, `bake`, `paintHit`, `bake`, `finish`, `endGame`), config.

Values (from SPEC_MCC section 4 / COINS.md; MCC since MCC 29): room placement pool 175 first, minus 17 per place (175,158,141,124,107,90,73,56,39,22); course placement pool 500,400,320,255,200,155,120,95,75,55 (11th and later = last value). Pools are TEAM pools; each online member gets `ctx.teamShare(pool, onlineMembers)` (= pool/4 with the default config). Do not multiply by `teamCoinFactor`.

- **Room ranking:** for each challenge stage s, the lanes that cleared it are ranked by `roomTicks[s]` ascending (ties: earlier `clearTick`). Config `coins.room-rank: duration` (alternative `clear-order`). Teams that never clear s get nothing for s.
- **Provisional place** announced at clear time = 1 + number of lanes already cleared with `roomTicks <` mine. Final place is recomputed at the end for payment (it only matters if a slower-started team clears faster later; this is the MCC "bar graph" behaviour). 
- **Pay at the end** (`coins.pay-timing: end`, default; `immediate` = classic behaviour using `addObjectiveCoins(...,"ROOM COMPLETED!",...)` at the clear). At the end, per lane per member: one `ctx.addCoins` per room placement line `"Room <title> placement (2nd)"` and one `"Course placement (1st)"`. Chat line is printed by the core. Offline members: skip (they are not online to share).
- **Remove personal coins:** MCC pays nothing per kill/paint/ingredient. Add `mcc15.coins.personal: false`; when false, `onKill`, `flushPaint`, the wave/painting/cake/ingredient payouts and `award()` do nothing (keep the counters `d.kills` etc. for stats). Delete `finish-bonus`. Keep the `ctx.addKillCoins` call ONLY if `personal` is true.
- **Room pool with fewer teams:** place is the rank among teams that cleared the room; with 3 teams the first gets 175, the second 158, ... (no renormalising; documented in COINS.md).
- **Course pool:** `l.place` among finishers; DNF = 0.

**Config (new top-level block replaces the stale classic one for this game, keep key names):**
```
coins:
  room-first: 175
  room-step: 17
  room-minimum: 0
  course-placement: [500, 400, 320, 255, 200, 155, 120, 95, 75, 55]
  room-rank: duration        # duration | clear-order
  pay-timing: end            # end | immediate
mcc15:
  coins:
    personal: false          # MCC pays no personal coins here
```
(The classic `GridRunnersGame` also reads `coins.*` but is no longer registered; keep the keys.)

**Verify:** 3-team run with `game-seconds: 300`: end log `[GR15] pay lane 0: room1 175 (1st) ... course 500` per team; total per player for a perfect team = e.g. (8 * 175 + 500)/4 = 475. The core prints `+43 coins (Room ...)` lines to chat at the end only.

---

## Task 6 (MUST): sidebar / bar HUD

**File:** `Mcc15Game.updateSidebar`, `playerTick` action bar, `tick`. Update at most every 10 ticks (rooms time) — sidebar lines must be cheap.
- **Shared lines** (`ctx.setSidebarLines`): `§eRooms Completed:` then top 5 lanes by `stage-1 cleared count` (finished lanes first, then by course place): `"<label>§7: §f5§7/8"`, finished `§a✔ 2nd`, DNF at the end `§cDNF`. More than 5 teams: show 4 plus `§7...and N more`. (Max ~6 shown.)
- **Per-player footer** (`ctx.setSidebarFooter(uuid -> lines)`): `§bCURRENT ROOM: §f<TITLE UPPERCASE>` , `§bROOM TIME: §f00:41` (live: `(gameTick - enterTick)/20`, `--:--` if nobody entered), `§bROOMS COMPLETED: §f3§7/8`. For the sprint: `CURRENT ROOM: SPRINT`. Set once in `beginCountdown`, `setSidebarFooter(null)` in `cleanup`. Wrap the call in `try/catch(Throwable)`; if the core lacks it (NoSuchMethodError), put these three lines first in `setSidebarLines` instead.
- **Top bar:** 12:00 game clock (task 4), label `TIME LEFT`.
- **Action bar** (`Msg.bar`, every 10 ticks per player in `playerTick`): objective text by room: Beasts "Defeat all monsters to continue (2/3)", Targets "Shoot the targets to continue (7/12)", Painting "Copy the painting to continue (1/2)", Cake "Bake N cakes to continue (1/2)", Bridge/Climb/Digits per room text, exit phase "Get all players to the exit", sprint "Race to the Finish!". Strings in `Mcc15Course.ROOM_BAR[]`.
- **NICE:** top-left room pips (`McmFx.hudFont` row of 8 squares + sprint, filled for completed) via action bar prefix; skip if the hud font makes it hard.

**Verify:** two players of different teams show different ROOM TIME lines; top 5 rows reorder after a clear.

---

## Task 7 (MUST): chat, title and sound feedback on room clear

In `clearStage(l)`:
- To own team members: `ctx.showObjectiveBanner(uuid, "ROOM COMPLETED!", "<ROOM TITLE>")` (core graphic, no payment); chat `§aYour team completed §e[<Room>] §ain 00:35 §7in §6[2nd] §7place`; sound `Sound.UI_TOAST_CHALLENGE_COMPLETE` or pack sound `room_complete` via existing `sound(p,"room_complete",...)`; door open sound (already in `setDoor`).
- To everyone else (broadcast once per clear, not to the clearing team): `§7<Team> §7have completed §e[<Room>] §7in §6[2nd] §7place`. Throttle: only ranks 1-3 are broadcast to avoid chat spam in a 12-team game, but every team gets its own line (config `mcc15.chat.broadcast-top: 3`).
- Entering a room (first teammate): title `"<ROOM TITLE>"` + objective text to the whole lane (existing `enterArea` does it per player; switch to lane-wide on first entry) plus sound `room_<name>`.
- Sprint start: title `Race to the Finish!`. Course finish: title `COURSE COMPLETED` + `Sound.UI_TOAST_CHALLENGE_COMPLETE` + firework `McmFx.burst`.
- Countdown: keep `Starting in 3-2-1` titles (exists), add title `GET TO THE EXIT` only in rooms that clear by standing on exit pads (task 9: Bridge, Code).

**Verify:** tail the console / take a screenshot of the chat; line wording exactly as above.

---

## Task 8 (MUST for 8 rooms): annex geometry, code-placed

Why: the converted world has only 3 challenge rooms + sprint along +x. New rooms are built by code into the **unused part of each lane's 128-z slot** so they need no hand edits and no new world file.

**Placement (lane 0 coordinates; add `lane*128` to z for lane k):**
- Annex centre line z = 4256 + 64 = **4320**. Footprint z 4305-4335 (same 31-deep as existing rooms, +64), floor top y 64, walls up to y 80, ceiling y 81.
- Annex room i (i = 0..4 = stage 4..8) spans x **2160+32*i .. 2191+32*i** (so x 2160-2319), exit door at x = 2191+32*i, door size same as existing (1 x, 3 high y 64-66, z 4319-4320 -> doors at annex z 4319-4320). Entry for annex room 0 is by teleport; entry for room i>0 through door i-1.
- Add to `Mcc15Course`: `ANNEX_DZ = 64`, `ANNEX_BOX = new BoundingBox(2150, 55, 4296, 2330, 100, 4344)` (shift by lane), `annexRoomBox(i)`, `ANNEX_SPAWN[i] = {2164.5 + 32*i, 64.0, 4320.5}`, `ANNEX_DOOR_X[i]`.
- **Extend:** `LANE_BOX` checks used by `playerTick` and `SpectatorGuard.Zone` (replace `LANE_BOX` with the union of lane box and annex box), chunk tickets (`TICKET_CX0..CX1` x 130-145: annex x 2150-2330 -> cx 134-145 (inside) fine; add `TICKET_CZ` range for the annex: lane-0 z 4296-4344 -> cz 268-271; load `cz+lane*8` as for the main lane), `laneAtZ` (add annex check: local z in 4296..4344 -> that lane), `overview` stays.
- **Transit teleports (the only non-physical links):**
  - Stage 3 (Cake) cleared -> door 3 (cake exit, x 2255) stays CLOSED. After a 3 s countdown title "Teleporting to the next room", teleport all online members of that lane to `ANNEX_SPAWN[0]`. (`Mcc15Course.DOOR_X[3]` is opened only when the lane enters the sprint.)
  - Stage 8 cleared -> teleport all online members to the sprint spawn (old `ROOM_SPAWN[4]`, 2259.28/62.2/4255.88) and open door 3 then. Members already at the exit pad are teleported with the rest; stragglers are included (single exception to "no teleports", only at the 2 transits).
  - Flag it as an owner-visible decision: if the owner dislikes teleporting, the physical alternative is a code-built tunnel from the Cake exit; do NOT build that unless asked.
- **Build step (one-time, not per game):**
  - New class `Mcc15Annex` (+ `Mcc15AnnexRooms` if large). Method `buildShell(World, int lane)` builds, for one lane, 5 rooms: floor (`SMOOTH_STONE` y 63 + `WHITE_CONCRETE` checker top y 64), walls `QUARTZ_BLOCK` x/z outlines, ceiling `GLASS`? (use `BARRIER`-free: `WHITE_STAINED_GLASS`), lights (`SEA_LANTERN` ceiling every 6 blocks), exit doors as `IRON_BLOCK/NETHERITE_BLOCK` stack (same as `setDoor`) and room-specific static decor (task 9).
  - Run it via the existing `TickBuilder` (budget 20 ms/tick) from a new admin command... the game has no command class; instead run it **automatically at game `start()`**: check for the version marker `world/mcc15_gridrunners/annex.version` (plain text `1`) and a quick sampled block test (`world.getBlockAt(2160,63,4320+lane*128)` is SMOOTH_STONE); if missing, build for **all 12 lanes** (so later team counts need no rebuild), with `ctx.setSidebarLines(["§7Building new rooms..."])` and the same `LOADING` phase (the `go` runnable waits for the builder's `onDone`). Estimated 5 rooms x 32x31x18 = ~90k blocks per lane = ~1.1M blocks; with `setType(...,false)` and 20 ms/tick this is ~1-2 minutes one time. Write the marker (version string, bump it to force a rebuild when the geometry changes) only on completion. **Pre-warm:** log `[GR15] annex build lane N/12`; also build during plugin `onEnable` (not start) when the world exists and the marker is missing, so the first game does not wait. Both paths must be safe to call twice (builder `isRunning` guard).
  - **Safety scan before building:** for each lane sample the footprint's 8 corners and centre; if any block is not AIR/VOID, log `[GR15] annex footprint lane N not empty at x,y,z` and abort the build for that lane (the game then falls back to 3 rooms + sprint, `ORDER` truncated, with a log line). This guards against the unknown contents of the slot gap.
  - Per-game reset of dynamic annex features (lamps, bridge, targets, door blocks) lives in each room's `reset(Mcc15Lane)` and is called when the lane ENTERS that stage, plus once for all rooms at `resetLane` so doors are closed.
- World folder note: the annex is saved into `mcc15_gridrunners/region`. Commit policy: the world folder is not source; do not add region files to git without the owner's say-so (AGENTS.md scope note).

**Verify:** after first start: `[GR15] annex built (12 lanes, N blocks, 83 s)`; `/tp 2170 66 4320` shows a lit room; restart server and run again: no rebuild (marker). Check lane 11 (`z + 1408`).

---

## Task 9 (MUST: first 2 rooms, NICE: rest): five ORIGINAL rooms

Not copies of MCC builds: new layouts in MCC style (objective, door, team splits). All use one class per room implementing a small interface `Mcc15Room { void build(World,lane) /*static decor, task 8*/; void reset(Mcc15Game,Mcc15Lane); void tick(Mcc15Game,Mcc15Lane); boolean handle...; String barText(Mcc15Lane); }`. Order and split: 

| Stage | Name | Split | Clear |
|---|---|---|---|
| 4 | **Target Booths** (MUST) | 1-1-1-1 | hit all targets |
| 5 | **Hold the Bridge** (MUST) | 2-2 | all players on exit pad |
| 6 | **Beacon Climb** (NICE) | none (all) | all lamps lit |
| 7 | **Code Wall** (NICE) | 2-2 | 4 rounds of the colour code |
| 8 | **Secret Digits** (NICE) | 1-1-1-1 | enter digits in order |

Each new room needs `ROOM_TITLE/TEXT/BAR`, a `Mcc15Course.ROOM_SPAWN`, config `mcc15.rooms.<name>.*`. Teams with fewer than 4 online players: see edge cases (task 11).

### 9.1 Target Booths (stage 4, shooting)
- Layout (annex room 0, x 2160-2191, z 4305-4335): four glass booths along the west wall at z 4309, 4315, 4325, 4331 (each 3x3, open to +x); 12 `TARGET` blocks on the east wall, 3 per booth sight line, behind walls so each booth sees exactly its 3 targets (booth k can only aim at wall section k via a slit of `GLASS_PANE`). Exit door at x 2191, z 4319-4320.
- Kit: `BOW` unbreakable + `ARROW` (infinite: re-give 1 arrow when slot empty, or `Infinity` enchant + 1 arrow). Players are assigned a booth (index in lane member order mod 4; fewer players -> they get several booths and a teleport pad between booths; see 11).
- Logic: `ProjectileHitEvent` (arrow, hit block TARGET in the lane's annex box) -> mark target i lit (`REDSTONE_LAMP` lit via `Lightable` or `GLOWSTONE`, particles, sound `BLOCK_NOTE_BLOCK_CHIME`). Count lit; `0/12`; arrows remove on hit. Clear at 12/12. Config `rooms.targets.count` fixed 12.
- Listener: add `onHit` branch for `Arrow`; arrow removal after 5 s via `Projectile.remove()`.
- Verify: log `[GR15] lane 0 targets 12/12`; door 4 opens.

### 9.2 Hold the Bridge (stage 5, 2-2 team physics)
- Layout: annex room 1 (x 2192-2223). Void-chasm floor (no blocks, y<45 respawn) splitting the room into **west ledge** (x 2192-2199), **middle island** (x 2207-2208, z 4318-4321) and **east ledge** (x 2216-2223, exit door x 2223). Two bridge strips of `LIGHT_BLUE_STAINED_GLASS` (1 wide z 4318 and z 4321) exist **only while** pressure plates are held: plate pair W (2 `OAK_PRESSURE_PLATE` on the west ledge at z 4316/4323) holds bridge 1 (west -> island); plate pair I (2 plates on the island) holds bridge 2 (island -> east). Plates are `HEAVY_WEIGHTED_PRESSURE_PLATE` replaced by simple **position checks** in `tick` every 5 ticks (player standing within 0.6 blocks of plate centre) -> no redstone needed. Bridge blocks toggled with `setType(...,false)`; players on a retracting bridge fall -> respawn rule (teleport to stage spawn, no damage).
- Mechanic: two players must stay on plates W while the other two cross to the island and stand on plates I so the first two can cross, then everyone goes to the exit pad (`x 2219-2222`, 4 blocks wide). Clear when all online team members stand on the exit pad (area 3x4) at once.
- Config: `rooms.bridge.exit-pad-required: all` (always all online members).
- Verify: log `[GR15] lane 0 bridge1=on bridge2=off`; standing on only 1 plate keeps the bridge off.

### 9.3 Beacon Climb (stage 6, parkour + lamps; NICE)
- Layout: annex room 2 (x 2224-2255): a ring of 6 platform islands (`SMOOTH_QUARTZ`, 2x2, 1-3 block gaps, rising from y 64 to 72) with `SEA_LANTERN`-off `REDSTONE_LAMP` on each top; stepping on a lamp's plate (position check) lights it; falling -> teleport to spawn (water not required). All 6 lit -> clear (`mcc15.rooms.climb.lamps: 6`). Positions in `Mcc15Course.CLIMB_LAMPS[]`.

### 9.4 Code Wall (stage 7, 2-2 info split; NICE)
- Layout: annex room 3 (x 2256-2287) split by a glass wall at z 4320 into north and south halves, each with its own entrance corridor (entry teleport assigns players alternately N/S). North wall shows a row of 4 coloured lamps (`RED/BLUE/YELLOW/LIME_CONCRETE` blocks), re-rolled each round; south wall has 4 `STONE_BUTTON`s on matching coloured blocks. The south pair must press in the north pair's order (they shout through chat; no voice relay).
- Logic: round counter 1..4 (`rooms.code.rounds: 3`), sequence length grows 3,4,5. Wrong press resets the round's progress (sound `BLOCK_NOTE_BLOCK_BASS`). Complete rounds -> door opens.
- Interact: `PlayerInteractEvent` on button blocks in annex box (`onInteract` must allow `RIGHT_CLICK_BLOCK` for these buttons; currently it denies all except chests).

### 9.5 Secret Digits (stage 8, 1-1-1-1; NICE)
- Four booths (each player's private clue), a central keypad of 9 buttons (1-9). Server draws 4 distinct digits and assigns one to each member (action bar every 20 ticks only to that member: `§eYour digit: 7`). Keypad requires the 4 digits pressed in ascending order, each by its owner; a wrong digit/owner resets the sequence. Clear on the 4th correct press.
- With fewer than 4 players, one player owns several digits.

### 9.6 Generic additions (all rooms)
- Door and exit text in `ROOM_TEXT`; use `Msg.title` on entry.
- Config `mcc15.rooms.<room>.enabled: true` for the 5 new rooms. If a room is disabled, remove it from `ORDER` at game start (rooms count shown as `x/N`, default 8).
- Fall/void check for annex: `y < 45` or off-annex-box -> teleport to current stage spawn.

---

## Task 10 (MUST): start flow and intro

**File:** `beginCountdown`, `go`.
- Players in start pens (existing), countdown 3-2-1 (existing `Starting in`), cages open + TNT blast (existing). Top bar `GAME STARTING IN` during intro (existing). Intro text: replace the two `Msg.send` lines with MCC-style: `§6§lGrid Runners §7- Complete 8 rooms, then race to the finish! You have 12 minutes.` + `§7Faster rooms and finishing earlier earns more coins.`.
- Door 0 opens for all lanes at `go()`; stage 1 per lane.
- `/mcm skipwait` still works.

## Task 11 (MUST): edge cases

1. **Fewer teams than lanes:** only lanes with members run (already: lanes built per team). Empty lanes stay inert (no room setup, no entities). Pools use only participating lanes; with 1 team: it gets 175/500 for rank 1.
2. **More teams than 12 lanes:** shared lane (existing `addSide`): lane state is shared, so their `finished`/`place` are shared; both sides get the same pool shares (log warn). Document; do not special-case more.
3. **Quitters / disconnects:** `online(l)` is computed at the moment of use; room clear conditions use online non-spectator members only. If a lane has 0 online members it freezes; at game end it is DNF. `PlayerQuitEvent` is not needed (core removes from `participants()`); on rejoin the core calls `onLateJoin` -> spectator (existing). **Better (MUST):** if the player was a member of a lane (`laneOf` contains him) and rejoins during the game, return false from `onLateJoin` handling: put him back at `roomSpawn(lane.stage)` as a participant (survival, kit by `enterArea`). Implementation: in `onLateJoin`, `if (own != null && !own.finished) { preparePlayer(player, ROOM_SPAWN[lane.stage]); enterArea(...); return true; }` else spectator.
4. **Team of 1-3 players:** all rooms must still be clearable by 1 player:
   - Target Booths: a player owns several booths; a **jump pad**? Instead: the 4 booths are connected by a corridor behind (all booths open to a back walkway) so one player can walk between them. Targets visible only from own booth slit, fine.
   - Hold the Bridge: with 1-3 online members add `assist` blocks: if online < 4, the bridge plates count as held by **any** player standing on them plus configurable `rooms.bridge.assist: true` which also holds bridge 1 for `fewer than 4` players for 8 s after plate release (timer) so a solo can cross. Exit pad requires all *online* members.
   - Code Wall: if online < 4, show the code on BOTH walls (no split) -> `rooms.code.assist-below: 4`.
   - Secret Digits: players own multiple digits (see 9.5).
   - Beasts/Painting/Cake: solvable alone; keep numbers (waves 3, paintings 2, cakes 2) unscaled. NICE: scale `beasts-waves` by 0.75 for <= 2 players (config `rooms.small-team-scale`).
   Add the config `mcc15.assist-below-players: 4` (use in the assists above).
5. **All members spectating after finish:** the lane is finished only via `finishLane`; do not mark lane finished when only some crossed (`finish.require-all`). A finished member that stays online is spectator and excluded from `online(l)` checks.
6. **`/mcm skip` while counting:** handled by `skipWait`.
7. **Server reload / stop mid-game:** `cleanup()` already removes entities; also `setSidebarFooter(null)`, cancel the annex `TickBuilder`, restore `setAttackSpeed(4.0)`.
8. **Annex missing/abort:** if the annex shell is not built for a lane, `ORDER` is truncated to the first 3 rooms for everyone, `ROOM_SPRINT` follows stage 3, UI counts `/3`.
9. **Players entering wrong lane/room:** the existing box check (`LANE_BOX`) keeps them in; extend with the annex box.
10. **Lane-shared entities:** keep `tagged(...)` with `laneKey` for all new entities (targets are blocks, not entities; arrows get `tagged`).

---

## Task 12 (MUST): briefing text

Files: `plugins/MinecraftMondayCore/briefings.yml` and `plugin-src/briefings.yml`. Delete the old `gridrunners:` block (lines 45-49) in both and add (the key must be `gridrunners15`):
```
gridrunners15:
  - "Clear 8 rooms in order, then sprint to the finish. 12 minutes."
  - "Each team runs its own lane; doors open when YOUR team clears the room."
  - "Faster rooms and a faster finish earn more team coins."
  - "Some rooms split the team 2-2 or 1-1-1-1. Talk to each other."
  - "You can't be hurt here. Falling just sends you back to the room."
```
Keep 4-5 lines like other games. Plugin-src copy is the jar default; the live file overrides per game. Rebuild/redeploy: the core jar must be rebuilt only if `plugin-src/briefings.yml` is the source of the jar default (the live file already works without a rebuild). Verify with `/mcm play gridrunners15` (briefing runs before the game) and check each tip shows.

## Task 13 (MUST): docs
- `game-plugins/COINS.md`: replace the "Grid Runners (`gridrunners`): current" section with `gridrunners15` rows: room placement 175 -17/place (team pool, split pool/4, paid at the end), course 500...55; remove the "OURS differences: clear order / paid as they happen" row; note personal coins are off.
- `game-plugins/GridRunners/README.md` + `GR15_VS_MCC.md`: update the comparison table to the new behaviour.

## Task 14: verification checklist (in-game, fast-test on, 2-3 test teams)
1. Start: briefing shows (task 12), countdown, cages open, door 0 opens for all lanes.
2. Team A clears Beasts then Painting; team B idle: only A's doors open; B untouched; A's sidebar shows `ROOMS COMPLETED 2/8` and its ROOM TIME resets per room.
3. Chat lines `Your team completed [..] in 00:41 in [1st] place`, others see `<Team> have completed ...`; banner + sound.
4. Take damage from beasts: no health loss.
5. Annex: clear Cake -> 3 s title, team teleported to annex room 0; clear 5 annex rooms; teleport to sprint; finish line -> `COURSE COMPLETED`, spectator.
6. `mcc15.game-seconds: 90`: time up -> DNF table, coins only for finished rooms; coins printed at the end by the core.
7. Quit and rejoin mid-room: back in the lane at the stage spawn.
8. Solo player run (1 player): every room clearable.
9. Logs: `[GR15] lane N stage S cleared`, `[GR15] pay lane N ...`, no exceptions.

## Do-not-guess list
- Briefing key is `gridrunners15`, not `gridrunners`.
- Never touch the sprint hall / finish geometry; only read it. Never write region files to git.
- Annex position (lane-local z 4305-4335, x 2160-2319) is derived from the lane layout, not verified in the world: run the footprint scan (task 8) before building.
- Teleport transits (Cake -> annex, annex -> sprint) and team-finish rule (`finish.require-all: true`) are plan decisions, not MCC-verified facts; keep them behind config and report them to the owner.
- MCC room-rank by duration vs clear order, and pay-at-end, come from the SPEC/COINS notes; keep the config switches.
- Core already applies the event multiplier and short-team bonus: never multiply coins yourself.
- Do not start a build/paste or world edit outside the annex step; no commits of the generator without owner OK (AGENTS.md).
