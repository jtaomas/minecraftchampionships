# PLAN: turn `meltdown15` into real MCC Meltdown (team-based)

Status: plan only, nothing built. Written 2026-12-01 for a build agent that will implement it without asking questions.
Research behind every number: `game-plugins/research/mcc_archive/meltdown/` (`notes.md`, `REFERENCE_IMAGES.md`).
**Owner rule: look at the reference images listed next to each feature before building it. Recreate, don't invent.**

---

## 0. Short answer to the owner's question: is it team-based?

**No.** The current `meltdown15` game is a PvE escape: every player starts in the same small start room and the whole
server walks one linear chain of 8 rooms together. Teams only change the armour/name colour and one "best side" line in
chat. Coins are individual, PvP is off, there is no team elimination and no team placement.

**Real MCC Meltdown is fully team-based PvP:** each team starts at its own entrance on the edge of the lab, all teams share
the rooms after release, bows freeze enemy players, heaters thaw your own teammates, one telepickaxe per team mines coin
crates (team pool), a team is eliminated when all its living players are frozen, and teams are paid by how long they
survived. 3 rounds per game. This plan makes `meltdown15` play exactly like that on our facility map.

---

## 1. Audit: current `meltdown15` (mcc15 package) vs MCC Meltdown

Code read: `Md15Game.java` (1050 lines), `Md15Listener.java`, `Md15Map.java`, `Md15Room.java`, `config.yml`
(`plugins/McmMeltdown/config.yml` = `src/main/resources/config.yml`).

| # | Feature | MCC Meltdown (source) | Current meltdown15 (where) | Verdict |
|---|---|---|---|---|
| 1 | Team structure | Each team has its own entrance on the outer edge; all teams released into one shared lab (R 00:14, map frame) | All players teleported to one start room (`beginCountdown`, `Md15Map.START_*`) | **WRONG** |
| 2 | Goal / round end | Coins + last team standing; round ends when one team is left (V) | Walk through 7 doors and out of the exit (`escape`, `fastTick`) | **WRONG** |
| 3 | Rounds | 3 rounds of 5:00 + overtime (W) | One run, `hard-cap-seconds` 1500 | **MISSING** |
| 4 | Map topology | Grid; outer rooms open from the start; inner ring and core locked, opened by timer (R, V) | Linear chain; each door opens when that room's own timer runs low (`tickRoom`, `startMelt`) | **WRONG** |
| 5 | Meltdown order | Fixed waves from the outside in (alerts ~84/104/139/184/229 s, full meltdown 279 s of 330) (V) | Per-room timer that starts when the first player walks in (`setupRoom`, `enterRoom`) | **WRONG** |
| 6 | Melt visual | Blocks go black in blobs and drop into a lava sea (R frames 240/243/310) | 5x5 sections -> magma -> air after 10 s (`scheduleMelt`, `meltSection`) | **PARTIAL** - keep the mechanism, change block, timing, ownership |
| 7 | Alarm lights / alarm | Lights flash, alarm when your room melts (W, R) | Redstone lamps lit + red dust + alarm sounds (`startMelt`, `alarm`) | **MATCH** - reuse |
| 8 | Doors | Doors are open; they slowly **lower** as a room reaches full meltdown and can lock players in (R, W) | Door **opens** when melting starts, closes when the room is gone (`setDoor`) | **WRONG (inverted)** |
| 9 | Warning texts | `ROOM MELTDOWN ALERT! Melting has begun.`, `FULL MELTDOWN IMMINENT! Protective doors are lowering.` (V) | `WARNING: MELTDOWN`, `DANGER: CRITICAL MELTDOWN` | **WRONG text** |
| 10 | Bow | Frost bow, one hit freezes an **enemy player** (R) | Bow freezes **mobs** (`Md15Listener.onProjectileHit` -> `freeze`) | **WRONG target** |
| 11 | Punching | Punch breaks enemy heaters (R) | Punch shatters frozen mobs for 3 coins (`shatter`) | **NOT MCC** - move behind `mobs.enabled` |
| 12 | Heater | One per player, thaws own team in 4-block radius, punchable by enemies (R, W) | None (exists in classic `MeltdownGame`) | **MISSING** |
| 13 | Telepickaxe + coin crates | One pickaxe per team, call with right-click, crates 10 coins team pool (R, W) | None | **MISSING** |
| 14 | Capture points + core | 4 capture stacks + core stack (18 crates each), barrier until unlocked (W, R, V) | None | **MISSING** |
| 15 | Facility Map item | Map item with room states, crate rooms, own cursor (R, W) | None | **MISSING** |
| 16 | Frozen player state | Ice block, `FROZEN` text, snow vignette, `Heat:` bar, hotbar turned to ice (R frame 155) | n/a | **MISSING** |
| 17 | Team elimination | All living members frozen -> team eliminated, `[☠☠☠] <Team> have all been eliminated!` (W, V) | None | **MISSING** |
| 18 | PvP | Arrows (freeze only) between teams | `w.setPVP(false)`, listener cancels all player-vs-player | **WRONG** |
| 19 | Mobs | None | Zombies/spiders/skeletons/blazes/vindicators per room (`spawnWave`) | **NOT MCC** - default off |
| 20 | Lava death | `<name> fell into molten lava` (V) | Lava -> eliminated "melted in the lava" (`fastTick`, listener) | **MATCH** (text change) |
| 21 | Frozen falling | `<name>'s ice block crushed them in a fall` (V) | n/a | **MISSING** |
| 22 | Spectating | Out players spectate | Spectator at death spot (`eliminate`) | **PARTIAL** - use overview point |
| 23 | Coins | Crate 10 team pool; freeze +25 (taken back on thaw); placement 210..30 team pool per round (W) | Room 10, escape 30, shatter 3, individual (`coins.*`) | **WRONG** |
| 24 | Sidebar | `Round: 1/3`, `Time left`, top teams, `Team: ●●●●` dots (R) | In facility / Escaped / Front room / Mobs shattered | **WRONG** |
| 25 | Player-count calls | `30/20/10 players remain!`, `Only 5..1 players remain!` (V) | None | **MISSING** |
| 26 | Pre-round | Tutorial texts in chat, `Starting in` title, teams held in their entrances (V) | 10 s countdown with movement lock in the start room | **PARTIAL** |
| 27 | Round end summary | `[Meltdown]: The survivors of this round are ...`, `Team placements:` list (V) | `X/Y escaped` + top shatterers | **WRONG** |
| 28 | Disconnects | (not documented) | Eliminated, no team logic | **PARTIAL** |
| 29 | Kit | Bow, heater, telepickaxe, Facility Map; team colours (R) | Bow (Infinity), arrow, team leather armour | **PARTIAL** |
| 30 | Hunger | Not a factor | Food locked at 20 | **MATCH** |
| 31 | World handling | n/a | Template copied to `mcc15_meltdown_run` every game; template never touched (`prepareWorld`) | **MATCH** - keep |
| 32 | Round reset | Map is whole again each round | n/a | **MISSING** |
| 33 | Overtime | "5 Minutes + Overtime" (W) | None | **MISSING** |

R = rule video, W = wiki, V = MCC 26 admin POV (measured), see `notes.md`.

### Top 10 differences (priority order)
1. Not team-based: one shared start room instead of a team entrance per team.
2. PvE escape instead of PvP: bows freeze mobs, not enemy players; PvP is disabled.
3. No team elimination ("all living members frozen") and no survival placement coins.
4. No heaters / thawing.
5. No telepickaxe, coin crates, capture points or core.
6. Linear room chain with per-room timers instead of an outside-in meltdown schedule with locked inner ring/core.
7. Doors are inverted (open when melting instead of lowering and locking you in).
8. 1 round instead of 3 rounds of 5:00 + overtime, no map reset between rounds.
9. Coin values are invented (room/escape/shatter) instead of MCC's crate 10 / freeze 25 (-25 on thaw) / placement 210..30.
10. No Facility Map item and no MCC HUD/chat (frozen screen, `Team: ●●●●`, players-remain calls, round summary).

---

## 2. Target rules (what to build) - summary of the research

- 3 rounds. Each: pre-round countdown in team entrances -> release -> 300 s timer -> overtime (30 s) -> round over.
  The round ends early as soon as only one team is alive (exception below).
- Rooms melt in waves from the outside in. Each wave: warning (yellow -> orange on the map, alarm) -> `ROOM MELTDOWN
  ALERT! Melting has begun.` -> blocks blacken and drop into lava over 30 s -> doors lower in the last 10 s -> gone.
- Inner ring (our atrium) opens at 90 s, capture crates at 100 s, central core doors at 150 s, core crates at 200 s,
  `FULL MELTDOWN IMMINENT!` at 250 s, the core melts in overtime.
- Kit: Frost Bow (one hit freezes an enemy), Heater (one per player), Telepickaxe (one per team, right-click to call),
  Facility Map.
- Frozen = encased in ice, can't move/act. Teammate heaters thaw you (4 blocks, more heaters faster). Thawed -> the
  shooter loses the 25 coins. Team with every living member frozen = eliminated.
- Coins (base x1.0): crate 10 (team pool), freeze +25 / thaw -25, placement per round 210/190/170/150/125/100/80/60/45/30
  (team pool).

---

## 3. The facility layout we will use (no template edits)

Reference images (open these): `research/mcc_archive/meltdown/map_analysis/facility_PLAN_layout_spawns_doors_crates.png`
(the plan's layout), `facility_topdown_y50-69_rooms_doors.png`, `facility_walkable_components.png`,
`facility_iso_full.png`; MCC topology for comparison: `images/wiki_MD-Layout.png`, `frames/rules_000113_..._facility_map_round_start.jpg`.

Our converted facility (template `mcc15_meltdown`, Bedrock coordinates 1:1) is a **ring of 7 big rooms (R1..R7)** around a
large central **atrium** (one walkable space: west hub x 0..47 / z 2121..2175 and east garden x 48..95 / z 2128..2175,
floor y63, ceiling y80). R0 (the old start room) sits on the east side. Ring rooms stand over a lava sea (y61-63); the
atrium has **no lava** under it. MCC mapping:

| MCC (Laboratory) | Ours |
|---|---|
| 10 outer spawn rooms | Ring rooms R1..R7 (+R0), with team spawn points T1..T10 in them |
| 2nd ring + 4 capture rooms | The atrium (zones `A_E`, `A_W`) with 4 capture points CP_N / CP_S / CP_W / CP_E |
| Locked plus / inner ring doors | New doorways N1..N7 + door D7 from the ring into the atrium, locked until 90 s |
| Central core | `CORE` zone around the purple glass display case at x19..25 / z2143..2149 |

**All geometry changes are done at run time on the run copy `mcc15_meltdown_run`, through the block journal (section
5.2), never on the template folder.** `prepareWorld()` already copies the template; keep that.

### 3.1 Zones (melt units) - replace `Md15Map.ROOMS` usage

Ownership: a block belongs to the **first** zone in this list whose box contains it (ring rooms first), so overlapping boxes
(R3/R5 vs A_W at x 0..6) are fine. Door boxes (D*, N*) never melt.

| Zone id | Box (x1,y1,z1 - x2,y2,z2) | Lava sea underneath | Notes |
|---|---|---|---|
| `R0` | 48,65,2162 - 59,70,2173 | yes (exists) | old start room; reached through D0 from R1 |
| `R1` | 41,65,2177 - 70,82,2206 | yes | spawn T1 |
| `R2` | 9,64,2177 - 38,88,2206 | yes | spawn T2 |
| `R3` | -31,65,2161 - 6,84,2198 | yes | spawns T3, T9 |
| `R4` | -28,65,2129 - -2,82,2148 | yes | spawn T4 |
| `R5` | -31,64,2089 - 6,83,2126 | yes | spawns T5, T10 |
| `R6` | 9,64,2081 - 46,84,2118 | yes | spawn T6 |
| `R7` | 49,64,2082 - 94,84,2126 | yes | spawns T7, T8 |
| `CORE` | 15,63,2139 - 30,79,2154 | **no -> fill** | core stack + display case |
| `A_E` | 48,63,2128 - 95,79,2175 | **no -> fill** | CP_E |
| `A_W` | 0,63,2121 - 47,79,2175 | **no -> fill** | CP_N, CP_S, CP_W |

"Fill": when an atrium/core section melts away, also set y60..62 of that column section to `LAVA` (journaled) so players
fall into lava like MCC instead of standing on the concrete sub-floor. The listener already cancels lava flow.

### 3.2 Doors - replace `Md15Map.DOORS` with a `Door` record

`record Door(String id, Box box, String zoneA, String zoneB, Kind kind)` where `Kind` is `RING` (template iron door, open
at release), `LOCKED` (template iron door, opens at the inner-ring event) or `CUT` (wall/window cut open at the
inner-ring event; before that it stays as the template wall - players can see into the atrium through the glass).

| Id | Box | Joins | Kind |
|---|---|---|---|
| D0 | 54,66,2175 - 57,69,2176 | R0-R1 | RING |
| D1 | 39,66,2190 - 40,69,2193 | R1-R2 | RING |
| D2 | 7,66,2186 - 8,69,2189 | R2-R3 | RING |
| D3 | -18,67,2159 - -15,70,2160 | R3-R4 | RING |
| D4 | -18,68,2127 - -15,71,2128 | R4-R5 | RING |
| D5 | 7,68,2102 - 8,71,2105 | R5-R6 | RING |
| D6 | 47,69,2094 - 48,72,2097 | R6-R7 | RING |
| D7 | 62,75,2127 - 65,78,2128 | R7-A_E | LOCKED |
| N1 | 63,66,2176 - 66,69,2176 | R1-A_E | CUT (template: glass window y67-70; floor stays at y65) |
| N2 | 22,66,2176 - 25,69,2176 | R2-A_W | CUT (glass window) |
| N3 | 7,66,2169 - 8,69,2172 | R3-A_W | CUT (wool/concrete wall, floor both sides y66) |
| N4 | -1,68,2134 - 0,71,2135 | R4-A_W | CUT (2 wide; lands on the hub mezzanine at y68) |
| N6 | 26,69,2118 - 29,72,2120 | R6-A_W | CUT (R6 floor y69, atrium floor y64: one-way 5-block drop) |
| N7 | 79,69,2127 - 84,72,2127 | R7-A_E | CUT (R7 floor y69 -> garden y66: one-way drop) |

Verified with the walkable-surface analysis (`facility_walkable_components.png`): both sides of each N door are walkable
at the listed heights. **Fall damage is turned off for this game** (section 6.10) so the drops are safe.

Opening a door = set every block in the box to AIR (journaled). Closing = **lower a shutter**: fill the box row by row
from the top (`y2` down to `y1`) with `POLISHED_BLACKSTONE_BRICKS` (MCC's dark shutter panels, see
`frames/rules_000316_meltdown_door_closing_lowering.jpg`), one row every `door-close-seconds / height` seconds. Before
filling a row, players standing in the box are pushed to the side whose zone is not melting (reuse `safeSpotIn` logic,
generalised to "centre of the target zone's side of the door box + 1.5 blocks").

A door starts lowering when **either** joined zone reaches `MELTING` and its melt clock passes `melt-seconds -
door-close-seconds` (default 30 - 10 = 20 s into the melt), and at the `FULL MELTDOWN IMMINENT` event every door
that is still open lowers (MCC "Protective doors are lowering").

### 3.3 Team spawns ("entrances")

Coordinates = feet position (block x + 0.5, y, z + 0.5). All are verified flat 5x5 floors inside the room.

| Spawn | Room | x, y, z | Yaw |
|---|---|---|---|
| T1 | R1 | 68, 66, 2197 | face room centre |
| T2 | R2 | 14, 66, 2194 | " |
| T3 | R3 | -14, 66, 2193 | " |
| T4 | R4 | -19, 68, 2134 | " |
| T5 | R5 | -26, 66, 2096 | " |
| T6 | R6 | 27, 69, 2094 | " |
| T7 | R7 | 76, 66, 2104 | " |
| T8 | R7 | 54, 69, 2103 | " |
| T9 | R3 | -3, 66, 2171 | " |
| T10 | R5 | -1, 66, 2115 | " |

Yaw: `Math.toDegrees(Math.atan2(-(cx - x), cz - z))` towards the zone box centre (cx, cz).

Use order (spread out first): `T1, T5, T7, T3, T6, T2, T4, T8, T9, T10`. With N sides, use the first N spawns
(N <= 10). More than 10 sides (only possible with solo testers): side i uses spawn `i % 10` and is offset by
`(+3, 0, +3)` per lap; log a warning.

**Entrance cage** (MCC teams wait inside their entrance): at round setup build a team-coloured stained-glass cage on the
5x5 around each used spawn: walls on the 5x5 perimeter from y to y+2 and a roof at y+3 over the 5x5. Only replace blocks
that are `isAir()` or `LIGHT`. Material: `McmFx.glassOf(teamColor)` (white glass for solo sides). At release remove the
cage (journal restore of exactly those blocks), play `mcc15:md.meltdown_entrance` (fallback
`BLOCK_IRON_DOOR_OPEN`). Reference: `frames/rules_000019_meltdown_spawn_door_orange_frame.jpg`,
`frames/mcc26_015505_meltdown_spawn_room_release.jpg`, `frames/mcc26_015440_meltdown_starting_in_countdown.jpg`.

Rotation: shuffle the side order once per game; in round r side i uses spawn `used[(i + r - 1) % used.size()]`.

### 3.4 Capture points and core

Reference: `frames/rules_000049_..._capture_crates_accessible.jpg`, `rules_000125/128_..._capture_room_crates*.jpg`,
`mcc26_015640_..._capture_room_crate_stack.jpg`, core: `rules_000122_meltdown_core_center_crates_lava_moat.jpg`,
`mcc26_015840_meltdown_core_platform_crates.jpg`.

Each capture point = a 3x3x2 stack of 18 crates on the floor, centred on (x, z), bottom layer at y:

| Id | Centre x, y, z (bottom layer) | Zone |
|---|---|---|
| CP_N | 29, 64, 2127 | A_W |
| CP_S | 32, 64, 2168 | A_W |
| CP_W | 7, 64, 2144 | A_W |
| CP_E | 72, 64, 2153 | A_E |
| CORE | 22, 63, 2146 | CORE |

All four CP sites were verified flat 3x3 with 4 air blocks above. **Barrier**: a `LIME_STAINED_GLASS` shell around each CP
stack - 5x5 perimeter walls y..y+2 and a 3x3 roof at y+2 (only replacing air) - removed at the capture-crates event.

**Core** (the atrium's purple glass display case, panes at x19..25 / z2143..2149 / y63..71, a pink sculpture inside):
- Round setup: set the case interior x20..24 / z2144..2148 / y63..72 to AIR (removes the sculpture), place the core
  stack (RAW_GOLD_BLOCK) x21..23 / z2145..2147 / y63..64, and a `LIGHT_BLUE_STAINED_GLASS` inner shell around it
  (x20..24 / z2144..2148 / y63..65 perimeter + 3x3 roof at y65).
- 150 s `Doors to the central core are now open!`: remove all `PURPLE_STAINED_GLASS_PANE` in x19..25 / z2143..2149 /
  y63..71 (the case walls).
- 200 s second `Capture crates are now accessible!`: remove the light-blue inner shell.

### 3.5 Normal coin crates

Per round, scattered on floors: R1..R7 `6` each, R0 `3`, A_E `6`, A_W `6` (config `crates.per-zone`). Candidate cells are
computed **once per game** after `prepareWorld()` (the run world is identical every round thanks to the journal) and cached
per zone: walkable cell (solid floor at y-1, passable at y and y+1) owned by that zone, not within 3 blocks (Chebyshev)
of a door box, spawn 5x5 or CP stack. Each round pick the count at random with at least 4 blocks between crates
(retry up to 50 times, then accept fewer). Place `RAW_GOLD_BLOCK` at y (journaled), keep `Set<Long> crates` and
`Map<Long, String> crateZone`. Crate block: `RAW_GOLD_BLOCK` (not present anywhere in the template).

---

## 4. Round timeline (config `mcc15.schedule`, seconds after release)

Scaled from the measured MCC 26 round (alerts at 84/104/139/184/229 s and full meltdown at 279 s of 330 s; see
`notes.md` section 11, sheets `frames/mcc26_timeline_sheet_0..4.png`).

| t (s) | Event | Chat (broadcast, prefix `§e[▶] `) | Map/HUD |
|---|---|---|---|
| -20..0 | Pre-round (round 1: -30) | round 1: the 5 tutorial texts (section 6.12) one every 5 s; then title `Starting in` 5..1 | cages up, movement locked |
| 0 | Release | - | cages removed, ring doors D0..D6 opened |
| 30 | Wave 1 WARN: R1, R5, R7, R0 | to players inside: title `§c⚠ MELTDOWN WARNING`, alarm start | zones yellow |
| 50 | Wave 1 ORANGE | - | orange |
| 70 | Wave 1 MELT | to players inside those zones: `§c§lROOM MELTDOWN ALERT! §6Melting has begun.` | red; lamps lit |
| 90 | Inner ring opens: D7 opened, N1..N7 cut | `§b§lDoors to the inner ring are now open!` | A_E / A_W unhatched |
| 80 | Wave 2 WARN: R2, R3, R4, R6 | as wave 1 | |
| 100 | Wave 1 GONE; Wave 2 ORANGE; CP barriers removed | `§a§lCapture crates are now accessible!` | CP icons lit |
| 120 | Wave 2 MELT | ROOM MELTDOWN ALERT | |
| 150 | Wave 2 GONE; core case removed | `§b§lDoors to the central core are now open!` | core unhatched |
| 165 | Wave 3 WARN: A_E | | |
| 185 | Wave 3 ORANGE | | |
| 195 | Wave 3 MELT | ROOM MELTDOWN ALERT | |
| 200 | Core inner shell removed | `§a§lCapture crates are now accessible!` | |
| 205 | Wave 4 WARN: A_W | | |
| 225 | Wave 3 GONE; Wave 4 ORANGE | | |
| 235 | Wave 4 MELT | ROOM MELTDOWN ALERT | |
| 250 | FULL MELTDOWN IMMINENT: CORE WARN; every open door lowers | `§4§lFULL MELTDOWN IMMINENT! §6Protective doors are lowering.` | |
| 265 | Wave 4 GONE | | |
| 275 | CORE ORANGE | | |
| 300 | Timer 0 -> OVERTIME; CORE MELT | ROOM MELTDOWN ALERT; top bar label `OVERTIME!` (`setTimerLabel("OVERTIME!", false)`) | |
| 330 | CORE GONE -> everyone left falls into lava -> round over | | |

Stage rule per zone: `WARN` at w, `ORANGE` at w+20, `MELTING` at w+40, `GONE` at w+70 (config `warn-seconds: 20`,
`orange-seconds: 20`, `melt-seconds: 30`). The schedule therefore only needs each wave's warn time:
`waves: [{warn: 30, zones: [R1,R5,R7,R0]}, {warn: 80, zones: [R2,R3,R4,R6]}, {warn: 165, zones: [A_E]}, {warn: 205, zones: [A_W]}, {warn: 250, zones: [CORE], hold-melt-until: 300}]`.
`hold-melt-until` keeps CORE in ORANGE until the timer ends (overtime), then MELTING for 30 s.

Deviation from MCC (documented on purpose): MCC opens capture crates (79 s) before the inner ring (104 s) because its
capture rooms are reachable from the start; ours sit in the atrium, so they unlock 10 s after the inner ring.

---

## 5. Architecture

Extend the existing package `com.mcm.games.meltdown.mcc15`. Keep game id `meltdown15`, plugin wiring in
`MeltdownPlugin`, the run-world copy, chunk tickets, the listener's world protection, lamps, alarm/pack sounds.
Keep the classic `MeltdownGame` untouched; copy patterns from it (`onArrowHit`, `thaw`, `checkSideWipe`,
`awardPlacement`, `removeHeater`, `heatersNear`, `onCrateBroken`) - do not call into it.

### 5.1 Files

| File | Change |
|---|---|
| `Md15Map.java` | Add `Zone` definitions (3.1), `Door` list (3.2), `SPAWNS` + `SPAWN_ORDER` (3.3), `CAPTURE_POINTS`, `CORE_CASE`, `CORE_STACK` (3.4), `OVERVIEW` = (28.5, 100, 2150.5, yaw 0, pitch 70), `MAP_ORIGIN_X = -32, MAP_ORIGIN_Z = 2080` (6.9). Keep `ARENA`, `SPAWNERS`, `MOBS` (mobs flag). Remove `START_*` usage. |
| `Md15Zone.java` (new, replaces `Md15Room`) | `enum Stage { SAFE, WARN, ORANGE, MELTING, GONE }`; fields `id, box, lavaFill, stage, warnAt, orangeAt, meltAt, goneAt, holdMeltUntil, locked, List<Block> lamps, meltStartedTick`. Delete `Md15Room` once unused. |
| `Md15Journal.java` (new) | Block undo log for round resets (5.2). |
| `Md15Teams.java` (new) | Per-side state: `Side { key, color, List<UUID> members, Set<UUID> alive, Spawn spawn, UUID pickHolder, long pickCooldownUntil, boolean eliminated, int place }`; spawn assignment/rotation; team dots. |
| `Md15Combat.java` (new) | Freeze/thaw/heaters/frozen falling/team wipe (6.4-6.6). |
| `Md15Crates.java` (new) | Crate candidates, placement, CP/core barriers, telepickaxe (6.7, 6.8). |
| `Md15Meltdown.java` (new) | Zone schedule, melt sections, doors, lava fill, alerts (section 4, 6.3). |
| `Md15FacilityMap.java` (new) | `MapRenderer` for the Facility Map item (6.9). |
| `Md15Game.java` | Phases/rounds/scoring/HUD orchestration; delete the escape flow (`roomOf`, `enterRoom`, `escape`, `frontRoom`, `firstRoomSeconds`, `roomSeconds`, `meltLead`, `dangerAt`, `coinsRoom`, `coinsEscape`); keep mob code behind `mobs.enabled`. |
| `Md15Listener.java` | Section 6.11. |
| `config.yml` (both copies: `src/main/resources/config.yml` and `plugins/McmMeltdown/config.yml`) | Section 7. |
| `README.md` (Meltdown) | Rewrite the meltdown15 section for the new rules. |
| `game-plugins/COINS.md` | Meltdown section: note that `meltdown15` now pays MCC values per round x3. |

Target sizes: no single file above ~900 lines; Md15Game should shrink.

### 5.2 Round reset: block journal (`Md15Journal`)

Every block change the game makes goes through the journal:
```java
final class Md15Journal {
    private final Map<Long, BlockState> original = new LinkedHashMap<>();   // key = Md15Journal.key(x,y,z)
    void set(Block b, BlockData d)  { remember(b); b.setBlockData(d, false); }
    void set(Block b, Material m)   { remember(b); b.setType(m, false); }
    private void remember(Block b)  { original.putIfAbsent(key(b), b.getState()); }   // BlockState keeps tile data (banners, signs)
    /** Restores up to max blocks, newest-first; returns true when done. */
    boolean restoreSome(int max)    { ... state.update(true, false) ... }
    int size(); void clear();
    static long key(int x, int y, int z) { return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF); }
}
```
Between rounds call `restoreSome(25_000)` every tick until done (runs during the 10 s `NEXT ROUND IN`), then remove every
non-player entity in the run world (ice/text displays, arrows, items, mobs), clear crate/heater/frozen maps, rebuild
cages/CP shells/core setup/crates for the next round. If the journal is still not empty after 8 s, finish it
synchronously and log the count. Replace every direct `setType`/`setBlockData` in `meltSection`, `setDoor`, lamp
lighting (`startMelt` - lamps use `journal.set(lamp, litData)`) with journal calls.

---

## 6. Mechanics in detail

### 6.1 Phases and rounds (`Md15Game`)

`enum Phase { IDLE, LOADING, PRE_ROUND, RUNNING, OVERTIME, ROUND_END, RESETTING, ENDING }`, `int round` (1..rounds),
`int roundClock` (seconds since release), `secondTask` (20 ticks) and `fastTask` (2 ticks) as today.

1. `start(ctx)`: as today (sides, `prepareWorld`, chunk tickets) plus: `w.setPVP(true)`,
   `GameRule.FALL_DAMAGE false`, `NATURAL_REGENERATION false`, build zones/doors, scan lamps per zone, compute crate
   candidates (5.1/3.5), create the Facility Map view, `round = 1`, `beginPreRound()`.
2. `beginPreRound()`: assign spawns (3.3), build cages, teleport alive members into their cage (spread inside the 3x3
   interior: offsets (-1..1, -1..1)), `cleanupPlayer`, ADVENTURE, `giveKit`, place crates/CP shells/core setup, open ring
   doors? **no** - ring doors open at release. Timer `ctx.setTimer(n, n, round == 1 ? GAME_STARTING_IN : ROUND_STARTS_IN)`
   with n = `pre-round-seconds` (round 1: `first-pre-round-seconds`). Movement lock (existing `onMove` lock, now for
   PRE_ROUND). Round 1 prints the tutorial (6.12). Last 5 s: `McmFx.countdownTitle(players, "Starting in", n)`.
3. Release (`startRound()`): remove cages, open D0..D6, `phase = RUNNING`, `roundClock = 0`.
4. Every second while RUNNING/OVERTIME: `roundClock++`, run schedule events whose time == clock (section 4), tick zones
   (6.3), heaters/thaw (6.5), player HUD, players-remain calls, `checkRoundEnd()`.
5. `roundClock == round-seconds` -> `phase = OVERTIME`, top bar `OVERTIME!`.
6. `checkRoundEnd()` (also called right after any elimination):
   - `aliveSides = sides not eliminated with >= 1 alive member`.
   - If `initialSides >= 2` and `aliveSides.size() <= 1`: end now, **unless** exactly one side is alive, the core crates
     are accessible (t >= 200) and core crates remain -> keep running until they are mined, the core is GONE, or that
     side dies (MCC trivia). Note the remaining side keeps mining in that case.
   - If `initialSides == 1` (solo test): end when that side is eliminated or CORE is GONE.
   - If CORE is GONE: everyone still alive is eliminated by the melt (falls into lava) - they get the tied placement.
7. `endRound()`: `phase = ROUND_END`; pay placements for still-alive sides (all alive sides tie for place 1..k:
   `McmCoins.tiedShare(table, place, tied)`); broadcast summary (6.12); `ctx.setTimer(10, 10, NEXT_ROUND_IN)` (or
   `BACK_TO_HUB_IN` after round 3); make everybody spectator at `OVERVIEW` during the break; start the journal restore.
8. After 10 s: if `round < rounds` -> `round++`, `beginPreRound()`; else `endGame()` (final summary, `finishOnce`).

`skipWait()`: PRE_ROUND -> countdown to 1; RUNNING -> jump `roundClock` to 1 s before the next schedule event; ROUND_END ->
skip the break. `skipRound()`: end the current round now with standing placements (pay alive sides tied), then continue;
return true. `maps()`/`forceNextMap` unchanged (single map).

### 6.2 Kit (`giveKit`) - reference `frames/rules_000034_meltdown_telepickaxe_claim_hotbar.jpg`

| Slot | Item | Details |
|---|---|---|
| 0 | Frost Bow | `BOW`, Infinity + Unbreakable, name `§bFrost Bow`, lore "One hit freezes an enemy.", PDC `md15_item=bow` |
| 1 | Heater | `CAMPFIRE` x1, name `§6Heater`, lore "Place it to thaw frozen teammates (4 blocks).", PDC `heater` |
| 2 | Telepickaxe | holder: `DIAMOND_PICKAXE` `§6Telepickaxe` (PDC `pick`), others: `STONE_PICKAXE` `§7Telepickaxe §8(right-click to call)` (PDC `pick_call`); both unbreakable, `HIDE_ATTRIBUTES` |
| 3 | Facility Map | `FILLED_MAP` bound to the game's `MapView`, name `§9Facility Map` (PDC `map`) |
| 9 | Arrow x1 | needed for Infinity |
| armour | team leather chest/legs/boots | as today (`leather`) |

Health 20 (`resetHealth`), food locked (existing), `NATURAL_REGENERATION` off - nothing damages players except lava
anyway.

### 6.3 Zones, melting and doors (`Md15Meltdown`)

- `tickZones()` each second: advance each zone's stage by the schedule (section 4).
  - Enter WARN: players inside get title `""` / `§6§l⚠ §cMELTDOWN WARNING §6§l⚠`, `alarm(p, true)` (existing pack sound
    `md.meltdown_alarm_start`).
  - Enter MELTING: light the zone's lamps (journaled), send `ROOM MELTDOWN ALERT!` to players inside, schedule the melt
    sections, alarm loop every 7 s for players inside (existing `md.meltdown_alarm_loop`).
  - Enter GONE: set every remaining non-air, non-door block owned by the zone to AIR (batched: 20k blocks/tick via a
    small queue), lava fill for atrium/core zones, eliminate players still inside (see 6.6 for messages), remove crates
    of that zone from the crate set.
- Melt sections (rewrite `scheduleMelt`/`meltSection`): cut the zone box into 6x6 columns. Each column gets a start time
  `s = rng.nextInt(melt-seconds - 12)` (columns within 4 blocks of a door box get `melt-seconds - 12`, so exits go last).
  At s: every solid owned block in the column (y1..y2) -> `BLACK_CONCRETE`, non-full blocks -> AIR; play
  `BLOCK_LAVA_EXTINGUISH`, `Particle.LARGE_SMOKE`. At s + 6: those black blocks -> AIR; if the zone has `lavaFill`,
  set y60..62 of the column to `LAVA`. Reference: `frames/rules_000243_meltdown_melting_room_black_blocks_lava.jpg`,
  `rules_000310/313_...black_blocks*.jpg`, `rules_000240_meltdown_melted_room_lava_hole.jpg`.
  Never touch door boxes, the core display case before its event, or another zone's blocks.
- Doors: 3.2. `Md15Meltdown.tickDoors()` each second handles opening, lowering (one row per step) and the
  push-out of players.
- Locked zones: `A_E`, `A_W` are `locked` until the inner-ring event, `CORE` until the core-doors event (map hatching
  only - access is controlled by doors/case).

### 6.4 Freezing (`Md15Combat`) - reference `rules_000143`, `rules_000155`, `rules_000201`, `rules_000358`

- `ProjectileHitEvent` (listener): arrow from an alive, unfrozen participant hits an alive, unfrozen participant of
  **another side** while RUNNING/OVERTIME -> `combat.freeze(victim, shooter)`. Same side or frozen target: nothing.
  Always cancel the hit and remove the arrow (no damage, no knockback).
- `freeze(v, s)`:
  - `frozen.put(v, new Frozen(shooter, roundClock, savedHotbar))`; save inventory contents; replace slots 0..8 with
    `BLUE_ICE` named `§b❄ Frozen` (PDC `frozen`), keep armour.
  - Spawn a `BlockDisplay` of `ICE` scaled (0.9, 1.9, 0.9) at the player's feet (centred) tagged `md15_fx`; teleport it
    with the player every fast tick (they can still fall).
  - `v.setGlowing(true)` (MCC shows the outline only to teammates; Bukkit glow is visible to all - accepted).
  - `v.setFreezeTicks(v.getMaxFreezeTicks())` every fast tick (vanilla powder-snow vignette = MCC snowflake frame);
    **cancel `EntityDamageEvent` with cause `FREEZE`** for players in the run world (otherwise vanilla freeze damage).
  - Persistent title `§b§lFROZEN` (refresh every second, stay 30 ticks), sound `mcc15:md.meltdown_frozen`
    (fallback `BLOCK_GLASS_BREAK` pitch 1.5).
  - Coins: `ctx.addKillCoins(shooter, coinsFreeze, v, name, "You froze " + name + "!")` (core prints the `[+25.0]` line).
  - Broadcast `§e[▶] <coloured victim> §fwas frozen by <coloured shooter>`.
  - Team message to the victim's alive teammates: `§c<name> is frozen! §fPlace your §6Heater §fnear them.`
  - If the victim held the telepickaxe: it stays with them (a teammate can call it instantly, 6.7).
  - `checkSideWipe(side)`.
- Frozen players can't move horizontally (listener: keep from-x/z, allow y to drop so they fall when the floor melts),
  can't shoot, place, interact, drop, swap or click inventory. No self-thaw timer.

### 6.5 Heaters and thawing

- Place: `BlockPlaceEvent` with the `heater` item by an alive unfrozen participant, target block air, not inside a door
  box, a cage or a GONE zone, and the player has no active heater -> allowed (journal the block!). Record
  `Heater(block, side, owner, placedAt, expiresAt = clock + heater-seconds)`. Spawn a `TextDisplay` 1.2 above:
  `<team colour>■ §6Heater` (tag `md15_fx`). Item removed from the hand (normal placement).
- Every second: team-coloured `Particle.DUST` ring of radius `heater-radius` (24 points), `Particle.FLAME` on the block.
- Break by **enemy punch**: `BlockDamageEvent` on a heater by an alive unfrozen enemy -> remove at once (one hit), owner
  message `§cYour heater was smashed by <name>!`, puncher `§aYou smashed an enemy heater!`. Arrows never break heaters
  (nothing to do - projectiles don't break blocks). Teammate punch: `§7That's a teammate's heater.` Own punch: pick up
  (item back immediately, no cooldown).
- Expire at `expiresAt` or when its zone is GONE -> removed; item returns after `heater-cooldown-seconds`.
- Thaw: each second, for every frozen player F: `n = heatersNear(F, side)` (same side, distance <= radius);
  `F.heat += n / thaw-seconds` (1.0 = thawed). Action bar to F: `Heat: ` + 10 cells (`§b▮` filled per 10 %, `§8▮` rest)
  + ` §f(NN%)` (reference `rules_000155`). Particle `FALLING_WATER` under F while heating. At heat >= 1 -> `thaw(F)`:
  restore inventory, remove display, glow off, freeze ticks 0, title `§6§lTHAWED`, shooter loses the coins:
  `ctx.addCoins(shooter, -coinsFreeze, name + " was unfrozen by their team")` (only if the shooter is still a
  participant; MCC message `[-25] <name> was unfrozen by their team.`), sound `BLOCK_FIRE_EXTINGUISH`.

### 6.6 Elimination, team wipe, spectating

- `checkSideWipe(side)`: if the side has no alive **unfrozen** member -> `eliminateSide(side)`: every alive member is
  eliminated (frozen players shatter), broadcast `§c[☠☠☠] <sideLabel> §fhave all been eliminated!`, the side's
  players get title `§b§lTEAM FROZEN` and the lockout sound (`BLOCK_NOTE_BLOCK_BASS` x3 descending as fallback);
  everyone else hears `ENTITY_WITHER_SPAWN` at 0.4 volume. Placement = number of sides still alive after removal + 1;
  sides wiped in the same tick tie (`tiedShare`). Pay with `awardPlacement` (copy from classic: `ctx.teamShare(pool,
  online)` per online member via `ctx.addCoins(m, each, "Placed #" + place)`).
- Player elimination messages (broadcast, no prefix):
  - unfrozen player touches lava / y < 58 / is inside a GONE zone: `<coloured name> §ffell into molten lava`;
  - frozen player falls (floor melted) or is inside a GONE zone: `<coloured name>§f's ice block crushed them in a fall`;
  - frozen member of a wiped team: `<coloured name> §fshattered into a thousand pieces`;
  - quit: `<coloured name> §fleft the game`.
- On elimination: drop frozen state (shooter **keeps** the 25), release the telepickaxe if held, remove the heater
  (no return), clear inventory, `McmSpectator.makeSpectator(p, OVERVIEW)` and keep spectators inside `ARENA`
  (`McmSpectator.Zone.around`).
- Players-remain calls after every elimination: when total alive goes from > m to <= m for m in 30, 20, 10:
  `§e[▶] §b§l<m> players remain!`; when <= 5: `§e[▶] §b§lOnly <n> players remain!` on every change.

### 6.7 Telepickaxe (`Md15Crates`)

- Per side: `UUID holder` (null at round start), `long cooldownUntil`.
- Right-click (any action) with `pick_call` by an alive unfrozen member:
  - holder null -> claim: give the real pickaxe, team message `§e[▶] <name> §fhas claimed your team's telepickaxe.`
  - holder is someone else -> if `now < cooldownUntil` and the holder is alive and unfrozen: action bar
    `§cTelepickaxe cooldown: Ns`; else take it: old holder's slot 2 becomes `pick_call`, caller gets the real one,
    team message `§e[▶] <name> §ftook the telepickaxe.`
  - Every transfer sets `cooldownUntil = now + call-cooldown-seconds*1000`. Frozen/eliminated holder -> no cooldown.
- Right-click with the real pickaxe: nothing (message `§7You have your team's telepickaxe.`).
- Mining: `BlockDamageEvent` on a crate in the crate set by the holder with the real pickaxe, crate not barrier-locked ->
  `e.setInstaBreak(true)`; `BlockBreakEvent` -> cancel the vanilla break, set AIR through the journal, pay:
  `onCrateBroken` pattern from classic (each online member `ctx.addCoins(m, ctx.teamShare(coinsCrate, online), "Coin crate")`),
  sound `ENTITY_EXPERIENCE_ORB_PICKUP` 1.2, `Particle.WAX_OFF`. Any other block break/damage stays cancelled.
- Stats per player/side: crates mined (for the summary).

### 6.8 Capture barriers

At the capture event: journal-restore the CP glass shells (they were placed this round) - i.e. set them back to AIR - and
mark CP crates mineable. Core: section 3.4. Crates inside a still-closed barrier are ignored by `BlockDamageEvent`.

### 6.9 Facility Map item (`Md15FacilityMap`) - reference `rules_000113`, `rules_000322`, `rules_000325`, `mcc26_015455`

- In `start`: `MapView view = Bukkit.createMap(world)`; remove its renderers; `view.setTrackingPosition(false)`;
  `view.addRenderer(new Md15FacilityMap(game))` (`contextual = true`). Give `FILLED_MAP` with `MapMeta.setMapView(view)`.
- Canvas 128x128 = world x -32..95, z 2080..2207 (1 px = 1 block; `px = x + 32`, `py = z - 2080`).
- Each render (cache the base image once per second): background `#101014`; draw zone boxes as filled rectangles (draw
  order: A_E, A_W, CORE, R0..R7), 1 px light outline `#E0E0E0`:
  SAFE `#A9AAB6`, WARN `#E6D21E` (yellow), ORANGE `#E07A1E`, MELTING `#B81414` (red), GONE `#000000`;
  locked zones: diagonal stripes `#3A3A44`/`#24242C` (2 px). Capture points with crates left: 5x5 `#3A7BA8` square with a
  3x3 `#F2C318` centre; core the same. Spawns: 3x3 `#7A7A82` stubs at T-points used this round.
  Use `canvas.setPixelColor(x, y, java.awt.Color)` (Paper 1.21).
- Cursor: `MapCursorCollection` with one `MapCursor.Type.PLAYER` at the viewer's position (`(px*2-128)`,
  `(py*2-128)` clamped to -128..127, direction `((yaw + 360) % 360) / 22.5`), plus teammates as `MapCursor.Type.BLUE_MARKER`.
- Item name `§9Facility Map`.

### 6.10 World rules

`prepareWorld()`: as today plus `w.setPVP(true)`, `FALL_DAMAGE false`, `NATURAL_REGENERATION false`,
`DO_IMMEDIATE_RESPAWN true`. Listener keeps: no block break/place except crates (holder) and heaters, no flow/fade/form/
physics, no item pickup/drop, food locked. Mob spawning: cancel everything unless `mobs.enabled`.

### 6.11 `Md15Listener` changes

| Handler | New behaviour |
|---|---|
| `onBreak` | allow only crate breaks by the holder (route to `crates.onBreak`), heater pick-up by owner; else cancel |
| `onPlace` | allow only `heater` items (route to `combat.onHeaterPlace`); else cancel |
| new `onBlockDamage(BlockDamageEvent)` | crate insta-break for holder; heater punch (6.5) |
| `onProjectileHit` | player-vs-player freeze (6.4); keep mob freeze only when `mobs.enabled` |
| `onDamageBy` | cancel all player-vs-player melee and arrow damage; keep the mob branch behind the flag |
| `onDamage` | cancel `FREEZE` and `FALL`; LAVA -> eliminate (`fell into molten lava` / frozen variant); any lethal damage -> eliminate |
| `onShoot` | cancel when frozen or not RUNNING/OVERTIME |
| `onInteract` | right-click `pick_call`/`pick` -> telepickaxe (6.7); `map` -> allow (vanilla map view); frozen -> cancel all |
| `onMove` | PRE_ROUND: lock as today; frozen: keep x/z, allow y; RUNNING: lava/void check moves here from `fastTick` |
| `onInventoryClick` | cancel armour slots (as today) and everything while frozen |
| `onQuit` | 6.13 |
| new `onRegain(EntityRegainHealthEvent)` | cancel `SATIATED`/`REGEN` in the run world |

### 6.12 HUD and chat

- Sidebar (`ctx.setSidebarLines`): `§fRound: §a<r>/<rounds>`, `§fTeams alive: §a<n>§7/<N>`, `§fPlayers alive: §a<n>`,
  `§fNext: §e<next event name> §7<mm:ss>` (next schedule event: "Meltdown", "Inner ring", "Capture crates", "Central
  core", "Full meltdown"). The core draws `Game Coins`.
- Footer (`ctx.setSidebarFooter(p -> ...)`): `§aTeam: ` + one char per teammate in fixed order: alive unfrozen `§f●`,
  frozen `§b●`, out `§7○` (reference sidebar in `rules_000034`). Solo sides: just the player.
- Top bar: `ctx.setTimer(left, total, label)` - PRE_ROUND `GAME_STARTING_IN`/`ROUND_STARTS_IN`, RUNNING `TIME_LEFT`
  (300 s), OVERTIME `setTimerLabel("OVERTIME!", false)`, ROUND_END `NEXT_ROUND_IN` / `BACK_TO_HUB_IN`.
- Action bar per player (when not frozen): `§7Room: §f<zone name> §8| <stage text>` where stage text is `§aSafe`,
  `§e⚠ Meltdown in <s>s`, `§6⚠ Meltdown in <s>s`, `§c§l⚠ MELTING - GET OUT`; plus `§8| §6Telepickaxe` if holder and
  `§8| §7Heater <s>s` while cooling down. Zone display names: R0 "Control Room", R1..R7 "Lab 1".."Lab 7", A_E "Garden
  Atrium", A_W "Main Atrium", CORE "Central Core".
- Round 1 tutorial (chat, every 5 s during the pre-round; exact MCC texts from `frames/mcc26_tutorial_text_crops.png`):
  1. `§f§lBows will freeze enemies in one-shot.` / `§fTo eliminate a team, all members must be frozen at once. However, players can unfreeze their own teammates using the heater.`
  2. `§e§lThe central areas of the lab contain large capture points of coin crates.` / `§7Use the map to navigate to these.` / `§fAs the game progresses, more of the inner labs will open, leading to the central core.`
  3. `§c§lGradually, rooms of the labs will begin to meltdown. An alarm will warn you.` / `§fBecause of this, it's best to keep moving, as falling into the lava will eliminate you with no chance of saviour.`
  4. `§e§lExtra tips:` / `§f• The map shows you coin crate rooms, as well as the state of the meltdown.` / `§f• Enemy heaters can be broken with a punch.` / `§f• Orange girders on the walls show you all the exits of a room.`
  5. `§e§lHow coins are scored in Meltdown:` / `§f• Capturing coin crates` / `§f• Freezing enemy players` / `§c• Coins are deducted if the player unfreezes`
  (Our map has no orange girders: keep the line, the owner asked for MCC texts; optional later: orange concrete
  frames around N doors.)
- Round end: `§6[Meltdown]§f: The survivors of this round are <coloured names joined with ", " and " and ">!` (or
  `§6[Meltdown]§f: Nobody survived this round.`), then `§f§lTeam placements:` and one line per side
  `§f<place>. <sideLabel>`. Reference `mcc26_015935_meltdown_round_end_survivors.jpg`,
  `mcc26_015945_meltdown_round_end_team_placements.jpg`.
- Game end: per player summary line `§6§lMeltdown §7» §fCrates: §e<n> §8| §fFreezes: §b<n> §8| §fRounds survived: §a<n>/3`.

### 6.13 Edge cases

- **Uneven team sizes**: everything is per side; a side of 1 is wiped as soon as that player is frozen (MCC rule).
  Coins: the core's short-team bonus already scales payouts - do not multiply again.
- **Solo testers** (sides `SOLO:<uuid>`): each solo player is a side with its own spawn, telepickaxe and placement. With
  one player online the round runs to CORE GONE or until they fall; placement 1 is paid if they survive.
- **Disconnect** (alive): eliminated with `left the game`; if frozen, the shooter keeps the 25; telepickaxe released
  (holder = null); heater removed; then `checkSideWipe` (a side whose remaining alive members are all frozen is wiped).
  If they were the last unfrozen member, their frozen teammates are wiped too - matches MCC.
- **Rejoin**: `onLateJoin` -> if the UUID is in `sideOf`: spectator at `OVERVIEW` now, re-added as alive with kit at the
  next `beginPreRound()` (if their side exists); return true. Unknown players: return false (core default spectator).
- **Spectators/staff**: not participants (core); keep them in spectator mode inside `ARENA`.
- **Nobody alive / all sides wiped at once**: tie for the last places; round ends.
- **Player inside a door box when it lowers**: pushed out to the safe side (3.2).
- **Player inside a cage at release**: cages only remove glass; nothing else needed.
- **Telepickaxe holder quits/freezes**: 6.7.
- **Heater placed in a zone that melts**: removed when the zone is GONE, item returns after cooldown.
- **Arrows on the ground**: removed on hit (existing); no pickup.
- **Admin `/mcm stop`**: `stop()` cancels tasks, clears tasks/journal, unloads the run world (template untouched).
- **Server lag**: all schedule events use `roundClock` (seconds), never wall clock; melt queues are batched.

---

## 7. Config (`mcc15:` section; defaults)

```yaml
mcc15:
  template-world: mcc15_meltdown
  rounds: 3
  first-pre-round-seconds: 30     # round 1: tutorial texts + "Starting in"
  pre-round-seconds: 15           # rounds 2-3
  round-seconds: 300              # MCC 5:00
  overtime-seconds: 30            # core melts during overtime
  between-rounds-seconds: 10      # "NEXT ROUND IN"; the map is restored meanwhile
  tutorial: true
  warn-seconds: 20                # yellow
  orange-seconds: 20              # orange
  melt-seconds: 30                # melting until gone
  door-close-seconds: 10          # doors lower during the last 10 s of a melt
  schedule:
    waves:
      - {warn: 30,  zones: [R1, R5, R7, R0]}
      - {warn: 80,  zones: [R2, R3, R4, R6]}
      - {warn: 165, zones: [A_E]}
      - {warn: 205, zones: [A_W]}
      - {warn: 250, zones: [CORE], hold-melt-until: 300}
    inner-ring: 90
    capture-crates: 100
    core-doors: 150
    core-crates: 200
    full-meltdown: 250
  freeze:
    thaw-seconds: 5.0             # one heater; n heaters = 5/n s
    heater-radius: 4.0
    heater-seconds: 20
    heater-cooldown-seconds: 10
  telepickaxe:
    call-cooldown-seconds: 3
  crates:
    per-zone: {R0: 3, R1: 6, R2: 6, R3: 6, R4: 6, R5: 6, R6: 6, R7: 6, A_E: 6, A_W: 6}
  mobs:
    enabled: false                # the old 15th-anniversary PvE monsters
    spawn-interval-seconds: 10
    max-mobs-per-room: 40
    freeze-seconds: 10
    mob-damage: 3.0
  pack-sounds: false
  debug: false
  coins:
    crate: 10                     # MCC: team pool per coin crate
    freeze: 25                    # MCC: per freeze, taken back if thawed
    placement: [210, 190, 170, 150, 125, 100, 80, 60, 45, 30]   # MCC team pool per round by survival order
    shatter: 3                    # only used with mobs.enabled
```
Remove `first-room-seconds`, `room-seconds`, `melt-lead-seconds`, `warning-at-seconds`, `danger-at-seconds`,
`coins.room`, `coins.escape`. Read old `spawn-interval-seconds` etc. from `mobs.*` (fall back to the old top-level keys for
one release). Update **both** config copies.

Coin sanity check (8 teams of 4, per game x3 rounds): ~70 normal crates + 90 capture crates per round available.

---

## 8. Work order (phases, most important first)

Build after each phase (`mvn -q package` in `game-plugins/Meltdown`), only when the owner allows a build/deploy.

**Phase 1 - Team PvP core (the owner's question).**
1. `Md15Teams`: sides, spawns T1..T10, cages, rotation, team dots.
2. `beginPreRound`/`startRound` with cages and movement lock; ring doors open at release.
3. Kit (bow, heater item, map placeholder `PAPER` if 6.9 isn't done yet), PvP on, fall damage off.
4. `Md15Combat`: freeze, frozen HUD, thaw by heaters, heater place/punch/expire, coins +25/-25.
5. Team wipe, elimination messages, spectating at `OVERVIEW`, placement coins, `checkRoundEnd` (single round).
6. Mobs off by default (`mobs.enabled`).
Exit test: 2 teams of 2 can freeze each other, thaw with heaters, a wipe ends the round with correct coins.

**Phase 2 - Facility meltdown.**
1. `Md15Zone` + zone table, ownership; `Md15Journal` (all edits journaled from here on).
2. Schedule (section 4) with WARN/ORANGE/MELTING/GONE, alerts, lamps, alarm.
3. Melt sections with black blocks, lava fill for atrium/core.
4. Doors: D7/N1..N7 inner-ring event, lowering shutters, push-out, FULL MELTDOWN event.
5. Overtime + core melt; round end by core gone.
Exit test: an idle round shows every wave on time, nothing melts outside its zone, doors close correctly.

**Phase 3 - Crates and telepickaxe.**
1. Crate candidates + scatter; telepickaxe claim/take/cooldown; mining + team pool coins.
2. CP stacks + lime shells + capture event; core case removal + inner shell + core crates event.
3. "Last team keeps mining the core" rule in `checkRoundEnd`.

**Phase 4 - 3 rounds.**
Journal restore between rounds, spawn rotation, round summary, final summary, `skipRound`, late-join re-entry.

**Phase 5 - MCC HUD polish.**
Facility Map renderer, sidebar/footer/action bar texts, tutorial, players-remain calls, pack sounds
(`md.meltdown_alarm_start`, `md.meltdown_alarm_loop`, `md.meltdown_frozen`, `md.meltdown_entrance`; fallbacks).

**Phase 6 - Docs.**
Meltdown `README.md` (meltdown15 section), `game-plugins/COINS.md` Meltdown section, config comments.

---

## 9. Reference images by feature (open before building)

All under `game-plugins/research/mcc_archive/meltdown/`.

| Feature | Images |
|---|---|
| Overall MCC topology / map item | `images/wiki_MD-Layout.png`, `frames/rules_000113_meltdown_facility_map_round_start.jpg`, `frames/rules_000322_meltdown_facility_map_midround_states.jpg`, `frames/rules_000325_meltdown_facility_map_round2_inner_ring.jpg`, `frames/mcc26_015455_meltdown_facility_map_round_start.jpg` |
| Our layout (zones, spawns, N doors, CPs, core) | `map_analysis/facility_PLAN_layout_spawns_doors_crates.png`, `map_analysis/facility_topdown_y50-69_rooms_doors.png`, `map_analysis/facility_walkable_components.png`, `map_analysis/facility_iso_full.png` |
| Team entrance / release / countdown | `frames/rules_000019_meltdown_spawn_door_orange_frame.jpg`, `frames/rules_000337_meltdown_spawn_room_windows.jpg`, `frames/mcc26_015440_meltdown_starting_in_countdown.jpg`, `frames/mcc26_015505_meltdown_spawn_room_release.jpg` |
| Kit / hotbar / telepickaxe chat | `frames/rules_000034_meltdown_telepickaxe_claim_hotbar.jpg`, `frames/rules_000346_meltdown_team_eliminated_telepickaxe_took.jpg`, `frames/rules_chat_crops.png` |
| Frozen player (world view) | `frames/rules_000143_meltdown_frozen_player_ice_block.jpg`, `frames/rules_000358_meltdown_frozen_player_nameplate.jpg`, `frames/rules_000234_meltdown_frozen_blocks_scatter.jpg` |
| Frozen player (own screen, heat bar, ice hotbar) | `frames/rules_000155_meltdown_frozen_overlay_heat_bar.jpg`, `frames/rules_000152_meltdown_frozen_overlay_doors_inner_ring_open.jpg` |
| Teammate outline | `frames/rules_000201_meltdown_frozen_teammate_outline_heater.jpg` |
| Heaters | `frames/rules_000204_meltdown_heaters_thawing_group.jpg`, `frames/rules_000207_meltdown_heaters_thawing_fire.jpg`, `frames/rules_000355_meltdown_heater_thawing_multiple.jpg` |
| Coin crates / capture stacks / barrier | `frames/rules_000049_meltdown_capture_crates_accessible.jpg`, `frames/rules_000125_meltdown_capture_room_crates.jpg`, `frames/rules_000128_meltdown_capture_room_crates_2.jpg`, `frames/mcc26_015640_meltdown_capture_room_crate_stack.jpg`, `images/wiki_Meltdown-Website.png` |
| Core | `frames/rules_000122_meltdown_core_center_crates_lava_moat.jpg`, `frames/mcc26_015840_meltdown_core_platform_crates.jpg`, `frames/mcc26_015845_meltdown_core_platform_crates_2.jpg` |
| Melting look / lava | `frames/rules_000240_meltdown_melted_room_lava_hole.jpg`, `frames/rules_000243_meltdown_melting_room_black_blocks_lava.jpg`, `frames/rules_000310_meltdown_melting_room_black_blocks.jpg`, `frames/rules_000313_meltdown_melting_room_black_blocks_2.jpg` |
| Doors lowering | `frames/rules_000316_meltdown_door_closing_lowering.jpg`, `frames/rules_000116_meltdown_door_orange_beams.jpg` |
| Chat lines / timeline | `frames/mcc26_timeline_sheet_0..4.png`, `frames/mcc26_015605_..._t0411_capture_crates_accessible.jpg`, `..._t0401_room_meltdown_alert.jpg`, `..._t0346_inner_ring_doors_open.jpg`, `..._t0246_central_core_doors_open.jpg`, `..._t0141_core_crates_accessible.jpg`, `..._t0101_ice_block_crushed_only5.jpg`, `..._t0051_full_meltdown_imminent_doors.jpg`, `frames/rules_000231_meltdown_you_froze_chat_plus25_shatter.jpg` |
| Tutorial texts | `frames/mcc26_tutorial_text_crops.png` |
| Round end | `frames/mcc26_015935_meltdown_round_end_survivors.jpg`, `frames/mcc26_015945_meltdown_round_end_team_placements.jpg` |

---

## 10. Test checklist

Run on the 25580 review server only when the owner allows; use `/mcm play meltdown15`, `/mcm skipwait`, `/mcm skip`.

Setup / world
- [ ] Template folder `mcc15_meltdown` unchanged after 3 games (compare file sizes / mtime before and after).
- [ ] Run world created, PvP on, fall damage off, no natural mob spawns (`mobs.enabled: false`).

Teams / spawns
- [ ] 2 teams of 2: each team appears in its own glass cage in its team colour, at different rooms (T1, T5).
- [ ] 8 teams: T1..T8 used, R7 holds two teams far apart; 10 teams: T9/T10 used.
- [ ] 3 solo testers: each gets a white cage, own telepickaxe, own placement.
- [ ] Movement locked during the countdown, cages vanish at 0, ring doors D0..D6 open.
- [ ] Round 2 and 3: teams start at different spawns than round 1.

Combat
- [ ] Arrow from enemy freezes: ice display, glow, snow vignette, `FROZEN` title, hotbar all blue ice, shooter +25 chat.
- [ ] Arrow on a teammate does nothing; melee does nothing; no freeze damage while frozen.
- [ ] Frozen player cannot move sideways, shoot, place, open inventory; falls if the floor melts.
- [ ] Heater: place, team-coloured ring, one per player, enemy punch breaks it in one hit, own punch picks it up,
      teammate punch refused, expires after 20 s, item back after 10 s.
- [ ] Thaw: 1 heater ~5 s, 2 heaters ~2.5 s, `Heat:` bar counts up, shooter -25 on thaw.
- [ ] Team with every alive member frozen -> `have all been eliminated!`, TEAM FROZEN title, spectators at the overview.
- [ ] Players-remain calls at 30/20/10 and every change at <= 5.

Meltdown
- [ ] Waves at 30/80/165/205/250 (warn) -> melting at +40 -> gone at +70; alert text only to players inside.
- [ ] Blocks turn black then vanish; nothing outside the zone changes; door boxes untouched by the melt.
- [ ] Atrium/core sections become lava when gone; walking into it -> `fell into molten lava`.
- [ ] Frozen player whose floor goes -> `'s ice block crushed them in a fall`.
- [ ] Doors lower during the last 10 s of a melt, push players out of the doorway, FULL MELTDOWN lowers all open doors.
- [ ] Inner ring at 90 s: D7 opens, N1..N7 are cut and walkable (N6/N7 drop without damage).
- [ ] Capture crates at 100 s (lime glass gone), core case at 150 s, core crates at 200 s.
- [ ] Timer 0 -> `OVERTIME!`, core melts, round ends at 330 s at the latest.

Crates / telepickaxe
- [ ] Nobody holds the pickaxe at release; right-click claims (`has claimed your team's telepickaxe.`).
- [ ] Teammate right-click takes it (`took the telepickaxe.`) only after the 3 s cooldown; instant if the holder is frozen.
- [ ] Only the holder mines crates (instant); each crate pays the team pool (10/4 each with mcc-team-size 4); locked
      crates cannot be mined.
- [ ] Last team alive + core crates left -> round continues until mined / core gone.

Rounds / scoring / HUD
- [ ] Placement paid once per side per round (210 ... 30), ties shared; 3 rounds then back to hub.
- [ ] Map is fully restored between rounds (glass windows at N1/N2 back, core sculpture back, no lava in the atrium).
- [ ] Facility Map shows zone colours changing, hatched locked zones, CP icons disappearing when mined, own cursor.
- [ ] Sidebar: Round, Teams alive, Players alive, Next event; footer `Team: ●●●●` colours correct.
- [ ] Round summary: survivors line + team placements; final per-player summary.
- [ ] Quit while alive/frozen/holding the pickaxe; rejoin mid-round -> spectator, back in next round.
- [ ] `/mcm skipwait` jumps to the next event; `/mcm skip` ends the round and starts the next; `/mcm stop` mid-melt
      leaves no tasks running and the next game starts clean.

---

## 11. Things that stay uncertain (keep configurable, don't guess harder)

Heater lifetime / cooldown / thaw speed (not published anywhere), exact per-room stage lengths, whether MCC rotates
entrances between rounds, MCC's exact frozen-player death trigger beyond the observed chat lines. All are config values
or isolated code paths above. Details: `research/mcc_archive/meltdown/notes.md` section 12.
