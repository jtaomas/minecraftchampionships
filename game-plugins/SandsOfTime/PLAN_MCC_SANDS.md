# PLAN: MCC Sands of Time on the Pyramid map (team-based)

Status: plan only (2026-12-01). Nothing in this file has been implemented. A build agent executes it top to bottom without
asking questions; every open point already has a chosen default below (marked **[D]**, tune after the first playtest).

Target: `/mcm play sandsoftime15` plays like MCC (Noxcrew) Sands of Time, fully team-based, on the converted MCC x
Minecraft 15th Anniversary pyramid (`mcc15_sandsoftime`), by **extending `PyramidGame`**. Must work with 10 teams of 4,
with short teams, solo testers, disconnects and spectators.

Evidence keys used below: **[W]** MCC wiki (mcchampionship.wiki.gg / fandom text saved in
`research/mcc_archive/sands_of_time/sot-2/downloads/source_text/`), **[G]** 2025 "Complete Guide to Sands of Time" captions
(same folder), **[O]** observed in footage (frames listed in §8), **[I]** inference, **[?]** uncertain, default chosen.
Research folders: `game-plugins/research/mcc_archive/sands_of_time/sot-1/` (dungeon), `sot-2/` (systems, HUD, coins),
`mcc_audit/` (this audit: map slices of the pyramid, party-map and lock-in frames).

---

## 0. Short answer

**Is it team-based today? No.** `PyramidGame` keys everything by player (`Map<UUID, Run>`): every player has their own
hourglass (`Run.ticksLeft`), every collectible is per player (`Run.got`, hidden per player), sand is applied to the
picker's own timer the moment it is touched, every player's run ends on its own, coins are paid per player at
`finishRun`, and the sidebar ranks players. The only "team" link is `Run.side`, which is stored and never used. All
teams share one pyramid world.

---

## 1. Audit table (MCC vs current PyramidGame)

| # | Topic | Real MCC Sands of Time | Current `PyramidGame` | Gap |
|---|---|---|---|---|
| 1 | Instance | Each team enters **its own copy** of the dungeon [W "Teams enter their own dungeons"]. 4-player teams. | One shared world for everyone, read-only template loaded directly (`PyramidMap.load`, autosave off). | **Major**: per-team run copies (§3 P1). |
| 2 | Timer owner | **One sand timer per team**, physical, in the team's hub [W][G "sand keeper"]. | One hourglass **per player** (`Run.ticksLeft`). | **Major** |
| 3 | Timer values | Cap **2:00**; after the **30 s grace** it starts at **1:50** (min run 2:20 = 30 + 1:50) [W trivia]. +10 s per sand, can't overfill [W]. | Starts 2:00, no cap, no grace (only `exit-grace-seconds: 3`). | Major |
| 4 | Sand | Sand is a **carried item**; deposit it at the timer (right-click, green arrow) [O sot-2 02/35][W]. Also: **1 sand = revive**, **2 sand = sacrifice** for coins [G][O 09]. | Touching sand adds 10 s instantly to the picker's own timer. | **Major** |
| 5 | Timer HUD | **No HUD timer**: only the physical gauge + dungeon-wide tick every 10 s, deeper at 30 s/20 s, every 1 s under 10 s [W]. Boss bar only for `GAME STARTING IN` and `SAND TIMER STARTS` [O sot-2 36/37]. | Action bar `⌛ m:ss` per player, permanent `PYRAMID SEALS IN` boss bar (10-min cap), title at 30/20/10. | Medium |
| 6 | Timer runs out | The team's exit **and** Sphinx close; everyone of that team still inside is **locked in**: put in an iron-bar cage outside the dungeon (looking at the exit portal), carried coins → 0, chat `[Sands of Time] The sands of time have sunken, and you got locked in! Don't be so greedy next time...` (red) [O mcc_audit 000024/000027]. **Banked team coins are kept** (MCC 17: `Your Coins 0 / Team Coins 0 / Banked Team Coins 894` after lock-in) [O 000027]. | Per player: "Hourglass ran dry" keeps **75 %** of carried coins and spectates. | **Major** |
| 7 | Exit | Purple portal under EXIT: banks **100 %** of carried coins, **cannot return**, free-roam end area [W][O sot-1 exit frames]. | Same idea (portal box z 86–88, keeps 100 %), then spectator. | OK (keep), make it team-aware |
| 8 | Sphinx bank | Sphinx in the hub banks carried coins for a **20 % fee**, you stay inside [W][G][O sot-2 04/05]. | **Missing**. | Major |
| 9 | Death | Player is **entombed** (tomb below the Sphinx), loses everything carried, coins **−20 %** [W]; items/coins drop at the death spot and can be recovered (lava destroys them) [G]; teammate pays **1 sand** at the tomb to revive; you respawn at the tomb and run back [G]. No auto-revive. | Death = run over, keep 75 % and spectate forever. | **Major** |
| 10 | Score | Coins: the carried coins you bank are the score; **banked team coins are split evenly among the team at the end** (MCC 8) [W]. No placement/escape bonus. | Each player paid `finalCoins` at `finishRun`; ranking per player. | **Major**: team pool via `ctx.addTeamCoins` (§3 P5) |
| 11 | Keys/vaults | 4 vaults (blue/red/green/gold), one key each, key items are carried and **shared by the team**; opening a vault is announced to everyone: `[Team] opened a vault!` [O sot-2 47]. Rusty keys (stackable) open small doors [G]. | 4 map tiers (iron ×5, gold ×2, diamond ×1, netherite ×1 keys; matching chests 50/100/200/400 coins). Keys per player; chest = per player. | Medium: keep the map's tiers (recreate, don't invent), make keys team items, add the vault announcement. |
| 12 | Coins | Physical gold on the floor, `+N` popup; worth more deeper [W]; vault = big burst you still have to carry out [O sot-2 26]. Normal room 5–72 unmultiplied, red vault ≈ 198, best individual run ≈ 1,100 unmultiplied [G][W]. | Map coin stacks 5/20/30, chests 50/100/200/400, kill +3, per player. Map total = 1,395 (74 stacks) + 1,050 (9 chests) = **2,445** base per copy. | OK values; make them per team. A full clear = 611 per player at /4, inside MCC's range. |
| 13 | Mobs | Husks, zombies, skeletons, spiders/cave spiders, creepers, blazes, silverfish, ravager room, stone-encased mobs; spawners drop coins (MCC 7); vexes removed MCC 17 [W][G][O]. | Waves every 10 s at the original server's mob anchors (zombie/skeleton/spider/husk/pillager/evoker; vex blocked), +3 coins per kill. Shared world, one global mob pool. | Medium: per instance; drop evoker [D]. |
| 14 | Start flow | `GAME STARTING IN 1:30` hold in the hub with 5 tutorial cards, then `SAND TIMER STARTS 0:30` (dungeon open, timer paused), then the timer drains [O sot-2 30–37]. | 10 s countdown in the waiting room, then GO. 3 lines of chat. | Medium |
| 15 | HUD | Sidebar: `Your Coins` / `Team Coins` / `Banked Team Coins` [O sot-2 39, sot-1 POV]; MCC 29 player statuses [W][?]. | Sidebar = top-5 players by coins. Action bar = own coins + own timer. | Medium |
| 16 | Disconnect | Since MCC 18 a disconnect is not a death: rejoin at your spot with gear, loot, coins and health + resistance [W]. | Quit = run over (keeps 75 %), never comes back (`onLateJoin` makes everyone a spectator). | Medium |
| 17 | Kit | Sword, pickaxe, shovel, bow + arrows, healing potion, sand, Rusty Keys, unique per-player **marker** (carpet), torches or team shield offhand [O sot-2 29/42]. Faster regen out of combat [O card]. | Stone sword + leather armour. | Minor |
| 18 | Game end | No fixed length: ends when every player is out or trapped; runs are 11–17 min [W table]. | Ends when all runs finished or 10-min hard cap. | Minor: cap → safety only (20 min) |
| 19 | PvP | PvE only. | No PvP. | OK |
| 20 | Map changes | — | Template world loaded read-only; nothing can change. | Run copies make doors/blocks/markers possible. |

**Top 10 differences** (impact order): 1 shared world instead of one dungeon per team · 2 per-player timers instead of one
team timer · 3 sand auto-applies instead of a carried item deposited at the hourglass · 4 run-out = 75 % kept instead of
team lock-in losing carried coins · 5 no Sphinx bank (20 % fee) · 6 death ends the run instead of tomb + 1-sand revive +
grave with 80 % · 7 coins paid per player instead of banked team pool split evenly · 8 keys/chests per player instead of
team-shared with a global vault announcement · 9 HUD shows a timer and a player ranking instead of the physical gauge,
ticks and Your/Team/Banked coins · 10 no 30 s grace / 1:50 start / 2:00 cap, and disconnect = elimination.

---

## 2. Classic `SandsOfTimeGame` team logic: verdict

**Reuse the logic, not the class.** Port these pieces (adapt names) into the new team code; do not re-register the
class and do not reuse `Dungeon`/`Layout` (procedural generator, irrelevant to this map).

Reusable (good, tested in play):
- `PS` + `Status {ACTIVE, DOWNED, ESCAPED, TRAPPED, QUIT}` and `inside()`: exactly the state model MCC needs.
- `members: Map<sideKey, List<UUID>>`, `bySide`, `insideCount(d)`, `sideMessage(d, msg)`, `sideBanked(d)`.
- Per-team timer drain in `slowTick` (grace, `d.time--`, `runOut(d)` → `trap()` every member still inside, `d.done`).
- `tickSound(d)`: per-team tick to members inside (every 10 s, every 1 s ≤ 10 s, lower pitch ≤ 30 s).
- `depositSand(p, d)`: takes only as much sand as fits under the cap, team message `added +Ns`.
- `bank(p, s, d)`: 20 % fee into `banked`.
- `shrine(p, d)`: revives the earliest-downed teammate for 1 sand held in hand.
- `endGame`: team ranking by banked coins and "split evenly" intent.

Not reusable / wrong for MCC:
- `MAX_TIME 150`, `GRACE 20`, `HARD_CAP 480`, `AUTO_REVIVE 20` (all non-MCC).
- `down()`: deletes all carried coins (MCC: grave with 80 %); auto-revive after 20 s (MCC: none).
- `endGame` split: divides by **online members** by hand. Replace by `ctx.addTeamCoins(sideKey, pool, ...)`, which already
  applies the MCC `/4` split and the core's short-team bonus (see `MinecraftMondayPlugin.addTeamCoins`); a manual division
  would double-apply or miss the bonus.
- `onQuit` strips and marks QUIT forever (MCC 18+: rejoin restores you).
- `stripGameItems` returns keys to their spawn (MCC: keys drop with your loot; only lava/void destroys → then return).

---

## 3. Phased changes (most important first)

All code is in `game-plugins/SandsOfTime/src/main/java/com/mcm/games/sandsoftime/`. New classes are package-private
`final` classes in the same package. Keep `PyramidGame` as the `McmGame` (id `sandsoftime15`, unchanged), and move state
into the new classes so `PyramidGame` stays the orchestrator. Do **not** touch `game-plugins/Meltdown`,
`game-plugins/GridRunners`, or any world folder on disk except the run copies this plan creates.

### Phase 1: one run copy of the pyramid per team (instances)

**Why first:** everything else (team pickups, doors, markers, graves, mobs per team) assumes each team has its own
dungeon, as in MCC.

New class `PyramidWorlds`:
- Constants: `TEMPLATE = PyramidMap.WORLD` (`mcc15_sandsoftime`, never loaded, never written);
  `RUN_PREFIX = "mcc15_sandsoftime_run_"`; run world `n` = `RUN_PREFIX + n` (n = 0..9 in a 10-team event).
- `static void purgeStale(JavaPlugin)` (call in `SandsOfTimePlugin.onEnable`): for every folder in the world container
  starting with `RUN_PREFIX`: unload the world if loaded (`Bukkit.unloadWorld(w, false)`), delete the folder.
- `CompletableFuture<Void> copyAsync(int count)`: on an async task, for n in 0..count-1: `deleteTree(run n)` then
  `copyTree(template, run n)` skipping `uid.dat` and `session.lock` (same as `Md15Game.copyTree`/`deleteTree` in
  `game-plugins/Meltdown/.../mcc15/Md15Game.java`; copy the code, don't import it). Template is 9.3 MB, 4 region files, so
  10 copies ≈ 93 MB of file copy, ~1–2 s off-thread.
- `World load(int n)` (main thread): `McmBuild.voidWorld(name)` (or `new WorldCreator(name).generator(new VoidGenerator())`),
  then every gamerule `PyramidMap.load` sets today **plus** `setAutoSave(false)`, `KEEP_INVENTORY true`,
  `NATURAL_REGENERATION true`, `SPAWN_CHUNK_RADIUS 0`, `setPVP(false)`, difficulty NORMAL, time 6000, spawn 2160 61 98;
  add plugin chunk tickets for chunks x 130..139, z −2..8 (`CX0..CZ1` in `PyramidGame`); remove every non-player entity.
- `void unloadAll(Location out)`: teleport any player in a run world to `out` (core lobby), remove tickets,
  `Bukkit.unloadWorld(w, false)`, then delete the folder on an async task. Called 5 s after `ctx.finish`, guarded by a
  generation counter (like `Md15Game.scheduleWorldUnload`).
- Change `PyramidMap.load()` so the template is **no longer loaded as a world**; it only checks
  `new File(container, WORLD, "level.dat")` exists. `PyramidGame.loadWorld()` becomes `templateOk()`.
- `SandsOfTimePlugin.onEnable`: stop creating the classic world `mcc_sandsoftime` (classic game is not registered; the
  `createWorld()` call and build queue can stay in the source but must not run at enable) **[D]**; call
  `PyramidWorlds.purgeStale(this)`.

New class `PyramidInstance` (one per run world):
```java
final class PyramidInstance {
    final int index; final World world;
    final List<PyramidTeam> teams = new ArrayList<>();     // normally exactly 1
    final List<Pickup> pickups = new ArrayList<>();        // spawned once per instance
    final Map<UUID, Integer> mobs = new LinkedHashMap<>(); // mob -> playSec spawned
    final List<Entity> decor = new ArrayList<>();          // gauge, sphinx, tomb, sacrifices, labels
    HourglassGauge gauge;                                  // Phase 4
}
```
Assignment rules (in `start`):
- Sides come from `ctx.sides()` (key `TEAM:<name>` or `SOLO:<uuid>`). Every side with ≥1 online participant gets a
  `PyramidTeam`.
- Config `pyramid.instances.max` **[D] 12**. If `sides ≤ max`: one instance per side (MCC). If more (e.g. 30 solo
  testers): `ceil(sides / max)` sides share an instance, round-robin. Shared instances keep **per-side** pickup state
  (see Phase 2), share mobs and the physical gauge shows the first team's time only; this fallback is for testing only.
- 10 teams of 4 = 10 instances, 40 players, ~1,100 ticketed chunks: fine on one Paper server.

Start sequence (replaces `start()` body after the config read):
1. Phase `PREPARING`: everyone teleported to the core lobby is fine; set `ctx.setTimer(…, GAME_STARTING_IN)` and sidebar
   `Preparing the pyramids…`. Call `copyAsync(instanceCount)`; when done, back on the main thread load **one world per
   tick** (`runTaskTimer` until all loaded) to avoid a long tick; then spawn pickups/decor for each instance, then go to
   `HOLD` (Phase 6) and teleport each team to the waiting room **of its own instance** (`LOBBY_X/Y/Z` unchanged).
2. If the template is missing or a copy fails: broadcast the error and `ctx.finish("Map world missing")` (as today).
3. `cleanup()`/`endGame` → `PyramidWorlds.unloadAll(ctx.lobby())` 100 ticks after `ctx.finish` (players are in the lobby
   by then).

Every place that uses the field `world` today must use the instance of the player/team instead: `home(inst)`,
`spectatorZone(p)` (return the zone of `p.getWorld()` if it is a run world of this game), `inWorld(w)` (true for any run
world of this game), mob code, pickups, `clearStrayEntities(inst)`.

### Phase 2: team model, team timer, team pickups

New class `PyramidTeam`:
```java
final class PyramidTeam {
    final String sideKey; final String label;      // ctx.sideLabel(sideKey)
    final org.bukkit.ChatColor color;               // ctx.teamColor(ctx.teamOf(firstMember)) or WHITE for SOLO
    final PyramidInstance inst;
    final List<UUID> members = new ArrayList<>();   // snapshot at start, online participants of this side
    int ticksLeft;                                  // team sand timer, in ticks
    boolean draining;                               // false during HOLD and GRACE
    State state = State.INSIDE;                     // INSIDE, DONE (all out/trapped), LOCKED (timer hit 0)
    double banked;                                  // banked team pool, base coins (Sphinx 80 % + exit 100 %)
    final Set<Integer> got = new HashSet<>();       // pickups this team has taken (by Pickup.idx)
    final Set<Integer> sacrificed = new HashSet<>();// sand-sacrifice altars used
    int lastTickSecond = -1;
    enum State { INSIDE, DONE, LOCKED }
}
```
Replace `Run` with `PyramidPlayer` (keep the file-local class name `Run` if easier, but add the fields):
```java
static final class Run {
    final UUID id; final String name; final PyramidTeam team;
    Status status = Status.ACTIVE;   // ACTIVE, ENTOMBED, ESCAPED, TRAPPED, OFFLINE
    Status beforeOffline;            // status to restore on rejoin
    int carried;                     // coins carried (unbanked), base coins
    int kills, sands, stacks, chests, revivesGiven;
    int tombSlot = -1; int entombedAtSec;
    Location lastSafe;               // last on-ground location inside the dungeon (grave position)
    ItemStack[] savedInv; ItemStack[] savedArmor; ItemStack savedOff; double savedHealth; Location savedLoc; // OFFLINE
    long lastHint, lastDamageMs;
}
enum Status { ACTIVE, ENTOMBED, ESCAPED, TRAPPED, OFFLINE }
boolean inside() { return status == ACTIVE || status == ENTOMBED || (status == OFFLINE && beforeOffline != ESCAPED && beforeOffline != TRAPPED); }
```
Maps in `PyramidGame`: `Map<UUID, Run> runs`, `Map<String, PyramidTeam> teams` (by sideKey), `List<PyramidInstance> instances`.

Timer (replace the per-run drain in `fastTick`):
- `slowTick` (every 20 ticks) → for each team with `state == INSIDE && draining`: `ticksLeft -= 20`; `tickSound(team)`;
  `gauge.update(team)`; if `ticksLeft <= 0` → `lockIn(team)` (Phase 3).
- Values (config, Phase 8): start **110 s** (after grace), cap **120 s**, sand **10 s**, grace **30 s** [W].
- Drain is per second (MCC ticks are seconds). Keep `fastTick` (2 ticks) only for position checks (exit box, void,
  pickups, graves, tomb cage).

Pickups become **team** pickups:
- `spawnPickups(inst)` spawns one set per instance (same code as today, `world` → `inst.world`).
- Collect check in `fastTick`: for an ACTIVE player, skip pickups with `team.got.contains(idx)`. On collect:
  `team.got.add(idx)`; if the instance has only this team → `e.remove()` for every `pk.shown` entity; in a shared
  instance → `p.hideEntity(plugin, e)` for every **member of the team** (online now; on rejoin re-hide in `onLateJoin`).
- `coin` → `run.carried += value`; MCC popup: action bar `§6+N ⛃` and `ENTITY_EXPERIENCE_ORB_PICKUP` (keep).
- `sand` → give **1 Sand of Time item** (Phase 3) instead of adding time.
- `key` → give the key item to the picker (team item; any teammate may use it); team chat `Name found the <Key>`.
- `armor` → equip on the picker (unchanged).
- `chest` → needs the key in **the opener's** inventory (any teammate can carry it); on open, `run.carried += value`
  (MCC: vault coins are carried, not banked), team title `Treasure! +N`, and for tiers ≥ 1 (gold, diamond, netherite)
  a **global chat** line exactly in MCC form: `<teamColour>[<Team>] §eopened a vault!` (sot-2 47). Iron = no broadcast.
- Kill coins (`onMobDeath`): `killer run.carried += killCoins` (unchanged value, now carried, not instant).

### Phase 3: sand item, deposit, lock-in, Sphinx bank, exit, death/tomb/revive, graves

Sand item (new helper in `PyramidGame` or reuse `Items.sand(n)`/`Items.SAND` from the classic `Items` class, already
initialised in `onEnable`): `Material.SAND`, name `§eSand of Time`, PDC kind `sand`, stack 64. Lore:
`§7Right-click the hourglass: +10s`, `§71 revives a teammate · 2 at an altar`. On deposit show the MCC line
`Sand was added to timer` (white, centre-bottom, `mcc_audit/frames/000012_mccp23_sand_added_to_timer_hub_sidebar.jpg`).

Interaction points (all **runtime entities on the run copy**: `Interaction` entity for the click box + `TextDisplay`
label + optional `BlockDisplay` props; no template edits). Coordinates are block coordinates in every copy; put them in
config `pyramid.points.*` so they can be tuned without code (defaults below were read from the map slices in
`research/mcc_archive/sands_of_time/mcc_audit/map_slices/`; **verify in game before shipping**, move by config if a prop
blocks a doorway):

| Point | Default | What |
|---|---|---|
| `hourglass` | `2160.0 50.0 64.0` (top of the 6×6 pedestal x 2157–2162, z 61–66; original `sand_timer` entity spot 2160 49 64) | Interaction 4.0 wide × 3.0 high: deposit sand |
| `sphinx` | `2168.5 51.0 51.5`, facing south | Interaction 2.5 × 3.0: bank |
| `tomb` | 4 slots `2147.5 51 49.5`, `2149.5 51 49.5`, `2151.5 51 49.5`, `2153.5 51 49.5` | entombed players stand here; Interaction 1.0 × 2.0 per slot |
| `sacrifice` | `2165.5 51.0 50.5`, `2171.5 51.0 50.5` | 2 sand-sacrifice altars beside the Sphinx [G "two sand sacrifices below and to the side of the Sphinx"] |
| `exit` | box `2155 51 86 → 2165 56 88` (existing `EXIT`) | escape |
| `start` | `2160.25 51.0 79.17` (existing `START_*`) | where the team enters the hub |

Hub geometry for reference (read from the template's block data): the hub is the hall x 2145–2174, z 48–85, ceiling
≈ y 59 (y 60 is the floor of the waiting room above). It has a **raised north platform** (floor y 50, feet y 51,
z 49–53), a **raised south platform** (floor y 50, z 74–85, where `start` is), and a **sunken centre** (z 54–73, floor
≈ y 46–47) with the hourglass pedestal in its middle (a 6×6 mud-brick ring x 2157–2162, z 61–66, top at y 50). North wall
z 46–48 with a doorway at x 2158–2161; exit portal on the south wall (nether portal blocks x 2155–2164, y 51–55, z 86);
side doorways on the west (x 2144) and east (x 2175) walls. The MCC layout rule "timer centre, exit on one side, Sphinx
on the far side" already holds: exit south, hourglass centre, Sphinx north.

Handlers (`PlayerInteractEntityEvent` on an `Interaction` tagged with PDC `sot_point` = `hourglass|sphinx|tomb:<slot>|sacrifice:<n>`;
cancel the event; only ACTIVE players of the **team that owns the instance** count; in a shared instance use the
clicker's team):
- **Deposit** (`hourglass`): port classic `depositSand`: hand must hold Sand of Time; `room = ceil((cap*20 - ticksLeft) / (sand*20))`;
  `use = min(hand, room)`; if `use == 0` action bar `§eThe hourglass is full`; else `ticksLeft = min(cap*20, ticksLeft + use*sand*20)`,
  sounds `BLOCK_SAND_PLACE 0.8` + `BLOCK_AMETHYST_BLOCK_CHIME 1.2`, `FALLING_DUST` particles at the gauge, team chat
  `§fName §7added §e+Ns §7to the hourglass` (no time readout in chat; MCC has no number) **[D]**. Allowed during GRACE too.
  Not allowed when `team.state == LOCKED`.
- **Bank** (`sphinx`): port classic `bank`: `fee = round(carried * 0.20)`, `team.banked += carried - fee`, `carried = 0`;
  sound `BLOCK_ENCHANTMENT_TABLE_USE`; message `§6The Sphinx accepts your offering: §e+N banked §7(fee F)`.
  Closed when `team.state == LOCKED` (action bar `§cThe Sphinx is sealed`).
- **Revive** (`tomb:<slot>`): clicker holds ≥ 1 sand; target = the run in that slot (must be ENTOMBED and on the same
  team); take 1 sand; `revive(target, by)`: status ACTIVE, full heal, Resistance 5 for 3 s, teleport to `start`, title
  `§aRevived §7by Name`, team chat. Not possible after lock-in.
- **Sacrifice** (`sacrifice:<n>`): clicker holds ≥ 2 sand and `!team.sacrificed.contains(n)`: take 2 sand,
  `run.carried += sacrificeCoins` (**[D] 25 base**; MCC gives "a few coins" [G], exact value unknown [?]), mark used,
  hide the altar's floating sand for this team.
- **Exit** (in `fastTick`, ACTIVE run inside `EXIT` box, after the 3 s exit grace): `team.banked += carried; carried = 0`;
  status ESCAPED; strip game items (keys go back to their podium for the team: remove `idx` from `team.got` and re-show
  the key pickup to the team; sand is lost); spectator in the instance (`SpectatorGuard.makeSpectator(p, home(inst))`);
  title `§a§lESCAPED! §7+N coins banked`; broadcast `<team colour>Name §aescaped`. Closed when LOCKED (portal is a dead
  end: velocity push back like today, action bar `§cThe exit is sealed`).
- **Death** (`onDamage` lethal, unchanged detection): `entomb(run, cause)`:
  1. Make a **grave** at `run.lastSafe` (updated in `fastTick` whenever the player is on ground and not in lava/void):
     `graveCoins = floor(carried * (1 - 0.20))` (MCC −20 %), plus all Sand of Time and key items in the inventory. If the
     cause is `LAVA/FIRE/FIRE_TICK/HOT_FLOOR/VOID` or the player fell below `MIN_Y`, there is **no grave**: coins and sand
     are lost, keys return to their podium (remove from `team.got`, re-show). [G "if you died in lava, the drops are
     destroyed"]
  2. Grave = `ItemDisplay` (gold block 0.5 scale, spinning) + `TextDisplay` `§6Name's loot §7(N ⛃, S sand, K keys)`; any
     ACTIVE teammate within 1.3 blocks collects it all (coins → collector's `carried`, items → inventory).
     Graves of a LOCKED team are removed.
  3. `carried = 0`; clear inventory except the kit; status ENTOMBED; `entombedAtSec = playSec`; assign the first free
     `tombSlot` of the team (≥ 5 entombed in one team: reuse slot 3 + offset 0.6 on x; teams are max 4 normally).
  4. Teleport to the tomb slot, gamemode ADVENTURE, Slowness 255 + Jump Boost 128 (cannot move/jump), invulnerable
     (cancel all damage for ENTOMBED), mobs cannot target. `fastTick` pulls them back if they move > 0.6 blocks.
  5. Title `§c§lENTOMBED §7— a teammate can free you with 1 Sand at the tomb`; team chat `Name died — 1 Sand at the tomb
     revives them`. Tomb label above the slot: `§c☠ Name §7— right-click with Sand`.
  - Solo testers / no one left to help: if the side's **registered size is 1** (`ctx.registeredTeamSize(sideKey) == 1`)
    the entombed player auto-revives after `pyramid.solo-auto-revive-seconds` **[D] 20** (OURS, not MCC). Teams of ≥2
    never auto-revive (MCC).
- **Lock-in** `lockIn(team)` (timer reached 0): `team.state = LOCKED`; for every run of the team with `inside()`:
  `carried = 0`, status TRAPPED (OFFLINE runs too), remove its graves; online ones: chat (exact MCC copy, red)
  `§6[Sands of Time]: §cThe sands of time have sunken, and you got locked in! Don't be so greedy next time...`, title
  `§4§lLOCKED IN!`, sound `BLOCK_END_PORTAL_SPAWN 0.6`, `SpectatorGuard.makeSpectator(p, home(inst))` (MCC puts them in
  an iron-bar cage facing the exit, frames `mcc_audit/frames/000024_mccp23_locked_in_cage_chat.jpg`,
  `000027_mcc17_locked_in_banked_team_coins_kept.jpg`; our cage = spectator in the hub **[D]**). Broadcast
  `<team> §cwas locked in! §7N trapped`. Banked coins stay (confirmed by frame 000027).
- **Team done**: after any status change, if no run of the team is `inside()` → `team.state = DONE` (if not LOCKED),
  broadcast `<team> §7has left the pyramid with §6N banked coins`. Gauge freezes.

### Phase 4: physical hourglass gauge (per instance), ticks, no timer HUD

New class `HourglassGauge` (all `Display` entities, non-persistent, in the instance world; no blocks changed):
- Look: **recreate this map's own hourglass prop**, which was a Bedrock entity model (`sand_timer`) and therefore did
  not survive the conversion (the pedestal is empty in the Java world). Frame
  `mcc_audit/frames/000610_party_hourglass_gauge_two_tubes.jpg` shows it on this exact pedestal: **two tall tubes**
  side by side (east–west) with a cream/sand-coloured core column between them, each tube banded from the bottom red
  (0–30), orange (30–60), yellow (60–90), green (90–120) with white numerals `30 60 90 120` and white 10 s tick marks;
  teal/blue trim plate at the base and top. Java MCC uses the same band language (single fill level inside fixed 30 s
  bands) [O sot-2 01/02/03, sot-1 sot_hub_timer_closeup_1920.png]; add the green down-arrow `⬇` deposit marker at the base.
- Geometry on the pedestal top (y 50.0; pedestal x 2157–2162, z 61–66), height 8 blocks to y 58.0 (2 blocks per 30 s
  band; ceiling ≈ y 59). Two tubes 1.6 × 8 × 1.6, centres at x 2158.4 and 2161.6, z 64.0; core column 1.2 wide between
  them (x 2159.4–2160.6). Entities:
  - 2 `BlockDisplay` glass shells `GLASS` 1.6 × 8.0 × 1.6 + 1 core `BlockDisplay` `SMOOTH_SANDSTONE` 1.2 × 8.4 × 1.2;
    2 trim plates `BlockDisplay` `CYAN_TERRACOTTA` 5.0 × 0.3 × 2.4 at y 50.0 and y 58.0; brightness 15/15 on all.
  - Per tube 4 `BlockDisplay` sand bands `RED_/ORANGE_/YELLOW_/LIME_CONCRETE_POWDER`, 1.4 × h × 1.4, band k (0 = red)
    bottom = 50.0 + 2k, `h = clamp((seconds − 30k) / 30, 0, 1) × 2.0`. Update once per second with
    `setInterpolationDuration(20)` (both tubes show the same level).
  - Numerals: per tube and per face (north and south) `TextDisplay` `§f§l30/60/90/120` (scale 1.3, `Billboard.FIXED`)
    at y 50 + 2k + 1.8, 0.85 blocks in front of the tube; white tick marks `§f—` (scale 0.8) every 10 s between them.
  - 1 `TextDisplay` at y 50.6, 1.4 blocks south of the core: `§a§l⬇ §fDeposit Sand` (scale 1.2); one more on the north
    side so it reads from both platforms.
  - Optional hub label like the party map (`000000_party_hub_start_hud_sandsoftime_label.jpg`): `TextDisplay`
    `§6⌛ §fSands of Time §6⌛` above the start, which the current code already spawns at the hourglass spot (move it
    to y 58.8 above the gauge).
- `update(team)`: `seconds = ticksLeft / 20.0`. LOCKED: all bands 0 and shell tinted `RED_STAINED_GLASS`.
- Audio `tickSound(team)` (port classic): only to the team's runs with `inside()` (ACTIVE + ENTOMBED), wherever they are:
  every 10 s `BLOCK_NOTE_BLOCK_BASEDRUM` vol 1.2 pitch 0.8; at 30 s and 20 s pitch **0.5** (deeper) [W]; ≤ 10 s every
  second pitch 1.4 + `BLOCK_NOTE_BLOCK_HAT`. At 30 s and 10 s also action bar `§e⌛ The sand is running low!`
  (no number) **[D]**.
- Remove the per-player titles at 30/20/10 and the action-bar timer. Config `pyramid.hud-timer` **[D] false**; if true,
  show `⌛ m:ss` in the action bar (accessibility/testing only, not MCC).
- Boss bar: `HOLD` → `GAME STARTING IN`, `GRACE` → `SAND TIMER STARTS` (`ctx.setTimer(left, 30, "SAND TIMER STARTS")`),
  after grace hide it: `ctx.setTimerLabel("", false)`. In the last 60 s of the safety cap only: `ctx.setTimer(left, 60, "PYRAMID SEALS IN")`.

### Phase 5: scoring (MCC coins), end of game

- Score = **banked team coins only** (Sphinx 80 % + exit 100 %). Carried coins of trapped players are lost.
- Pay once, in `endGame`, per team, ordered by `banked` desc:
  - `TEAM:` side: `ctx.addTeamCoins(sideKey, team.banked * perCoin, "Sands of Time: banked team coins (split evenly)")`.
    The core pays `pool / coins.mcc-team-size (4)` to each online member × short-team factor, i.e. exactly MCC's "split
    evenly" (MCC 8+). **Do not** divide or multiply by team size yourself.
  - `SOLO:` side: `ctx.addCoins(uuid, team.banked * perCoin, …)` (addTeamCoins would pay a solo only 1/4).
  - `coins.split-banked-evenly: false` (house option): pay each player their own banked share instead
    (`run.bankedOwn`, track it in exit/Sphinx).
- No escape bonus, no placement bonus (MCC has none; `coins.escape-bonus`/`coins.placement` stay house options = 0/[]).
- Values (base, the core applies the event multiplier): coin stacks 5/20/30, chests 50/100/200/400, kill 3, sacrifice
  25 [D], Sphinx fee 20 %, death keeps 80 %, lock-in keeps 0 %.
- End when no team has `state == INSIDE`, or at the safety cap `pyramid.hard-cap-seconds` **[D] 1200** (20 min; MCC has
  no cap, the longest MCC run is 17:10 [W]) → `lockIn` every team still inside.
- Results chat: `#n <team label> — N banked (escaped a/b, trapped c)` for every team (10 lines max), then the existing
  100-tick wait and `ctx.finish`.
- Update `game-plugins/COINS.md` (Sands of Time section: add the `sandsoftime15` rows above) and `README.md`.

### Phase 6: start flow, tutorial cards, kit

- `HOLD` phase **[D] 30 s** (`pyramid.hold-seconds`; MCC uses 90 s [O], shortened for our event pace): teams wait in
  their instance's waiting room (`LOBBY_*`), boss bar `GAME STARTING IN`. Show the 5 MCC cards in sequence (6 s each) as
  `McmFx.titleCard`-style chat panels or the core's objective banner if available; exact copy (sot-2 notes §9.1):
  1. **Teamwork** — "Sands of Time is a teamwork based PvE game! As a team, you must delve into a dangerous dungeon and
     escape with as many coins as you can find. *Careful you don't get locked in though!*"
  2. **Banking** — "At any point, you can walk out the dungeon and bank the coins you're carrying. But you cannot return
     after doing so. On game end, you only win the coins that you banked. Alternatively, you can stay inside and bank your
     coins at a Sphinx in your hub room, but this comes at a 20% fee."
  3. **Vaults** — adapt: "You will find large amounts of treasure in locked chests. They need a matching key. Communicate
     with your teammates to keep track of these."
  4. **Extra Tips** — "Each team member has a unique 'Marker' item… Health Regeneration is increased outside of combat."
  5. **Timer** — "The only way to keep track of time is the physical sand timer itself. Keep your eyes on it! The timer
     can be filled to a maximum of 2 minutes. Each sand block is worth 10 seconds. *Running out of time closes both the
     exit and the Sphinx.*"
  Images: `sot-2/frames/30_start_card_teamwork.jpg` … `34_start_card_timer_rules.jpg`.
- Final 3 s: `McmFx.countdownTitle(..., "Starting in", n)` (existing).
- `GO`: teleport each team to `start` of its instance, give the kit, `draining = false`, `ticksLeft = start*20` (110 s),
  boss bar `SAND TIMER STARTS 0:30` → after `grace` seconds every team `draining = true` and the "MCC 33 start sound"
  (`BLOCK_NOTE_BLOCK_BASEDRUM` ×3) plays.
- Kit (all unbreakable, `HIDE_ATTRIBUTES`): slot 0 iron sword, slot 1 bow, slot 2 arrows ×16, slot 3 one drinkable
  **healing potion** (`POTION`, `PotionType.HEALING`), slot 8 **marker** carpets ×32 (sand goes wherever it stacks); offhand team-coloured **shield** (`ShieldMeta` base colour = team dye); armour
  leather chest/legs/boots **dyed team colour** (map armour podiums still upgrade to iron). Markers: carpet colour per
  member index in the team: `[team dye, WHITE, BLACK, LIGHT_GRAY]` **[D]** (MCC: each player a unique marker);
  placing is allowed **only** for marker carpets on a solid top face in the run copy (`onPlace`: allow if the item has PDC
  `sot_marker`; everything else stays cancelled). Max 32 per player.
- Out-of-combat regeneration: in `slowTick`, ACTIVE players with no damage for 5 s get Regeneration I for 2 s **[D]**
  [O card 4].

### Phase 7: HUD per team, disconnects, spectators, mobs per instance

**Sidebar** (`ctx.setSidebarLines`, global, max 6 lines): one line per team sorted by banked:
`<label> §6N §7· <status>` where status = `§eINSIDE n` / `§aOUT` / `§4LOCKED`; for > 6 teams show the top 5 +
`§7+k more`. **No timer on the sidebar** (MCC).

**Per-player footer** (`ctx.setSidebarFooter(uuid -> lines)`, core 3.8.0+, wrap in try/catch `NoSuchMethodError`/
`AbstractMethodError`):
```
YOUR COINS: <carried>
TEAM COINS: <sum of carried of the team's runs inside>
BANKED TEAM COINS: <team.banked>
<name> ✔ / ☠ / ⇧ / ✖     (one line per teammate: green ACTIVE, red ENTOMBED, aqua ESCAPED, dark red TRAPPED, grey OFFLINE)
```
(MCC sidebar wording [O sot-2 39, sot-1 POV, mcc_audit 000012]; player statuses: MCC shows a top-right strip with one
icon per player, person = inside, exit arrow = out [O mcc_audit 000012/000030]; the footer lines are our equivalent).
Refresh every second.

**Action bar** every 10 ticks for ACTIVE players: `§6⛃ <carried>   §eSand <n>` (+ timer only if `hud-timer: true`).
ENTOMBED: `§cEntombed §7— waiting for 1 Sand at the tomb`. ESCAPED/TRAPPED: `§6<team.banked> banked`.

**Disconnects** (MCC 18+):
- `onQuit` during PLAYING with `inside()`: `beforeOffline = status`, `status = OFFLINE`, save location, inventory,
  armour, offhand, health; remove the player from mob targeting. Team timer keeps running; graves/keys they carry stay
  with them (in `savedInv`). Team chat `Name disconnected`.
- If the team locks in while they are offline: their carried coins are lost (TRAPPED).
- If **every** member of a team is OFFLINE, the team still drains (MCC behaviour [I]).
- `onLateJoin(player, ctx)` (core hands back rejoiners): if a `Run` exists:
  - `OFFLINE` + team INSIDE: restore inventory/health, teleport to `savedLoc` in the same instance world, status =
    `beforeOffline` (ENTOMBED → back to the tomb slot), Resistance 255 for 5 s (MCC "until the resource pack loads"),
    re-hide pickups the team took (shared instance only). Return true.
  - otherwise: spectator in their team's instance. Return true.
  - No `Run` (new player mid-game): spectator in instance 0. Return true.
- `onQuit` during HOLD/GRACE: same OFFLINE handling.

**Spectators / staff** (non-participants): at start put them in instance 0 (or the instance of the team with the most
members) as spectators via `SpectatorGuard`. `spectatorZone(p)` returns `Zone(p.getWorld(), ARENA, home(inst))` for any
run world, so a spectator stays in the instance they were sent to (SpectatorGuard blocks cross-world teleports).
Escaped/trapped players spectate their own instance.

**Mobs per instance** (`mobWave(inst)` every `waveSeconds`): players = ACTIVE runs in that instance; cap per instance
`min(pyramid.max-mobs [D] 16, 4 + 3 × playersInside)`; per wave `min(cap − alive, 2 + playersInside / 2)`; anchors
10–36 blocks from a player, not within 8 blocks of the hub start (existing `pickAnchor`, per instance). Types: keep the
anchor type but map `EVOKER → HUSK` **[D]** (evoker fangs are not in MCC SoT; MCC has husks); keep pillagers (they
are the map's own); keep blocking VEX. `ageMobs` per instance. `onTarget`: cancel unless the
target is an ACTIVE run. Kill → carried coins.

### Phase 8: config keys (`src/main/resources/config.yml` and the server copy `plugins/McmSandsOfTime/config.yml`)

The server copy currently has **no** `pyramid:` section (defaults come from code). Add this block to both files
(server copy: add only; keep its `coins:` section):
```yaml
pyramid:
  # Timer (MCC [W]): 30 s grace, then 1:50, cap 2:00, +10 s per sand.
  grace-seconds: 30
  start-seconds: 110
  cap-seconds: 120
  sand-seconds: 10
  hold-seconds: 30            # D (MCC 90): waiting room + tutorial cards before GO
  exit-grace-seconds: 3       # D: exit box ignored for the first seconds after GO/revive
  hard-cap-seconds: 1200      # OURS safety cap (MCC has none; longest MCC run 17:10)
  hud-timer: false            # MCC: no timer HUD; true = action-bar timer (testing/accessibility)
  # Coins (base, x1.0; core applies the event multiplier)
  coin-stack-values: [30, 5, 20, 30]   # map variant 0..3
  chest-values: [50, 100, 200, 400]    # iron, gold, diamond, netherite
  kill-coins: 3
  sphinx-fee: 0.20            # MCC [W]
  death-keep: 0.80            # MCC: -20 % on death [W]; the grave holds the rest
  sacrifice-cost: 2           # MCC [G][O]
  sacrifice-coins: 25         # D (MCC "a few coins")
  revive-cost: 1              # MCC [W][G]
  solo-auto-revive-seconds: 20  # OURS, only sides with registered size 1
  points-per-coin: 1.0
  # Instances
  instances:
    max: 12                   # more sides than this share instances (testing fallback)
  # Mobs (per instance)
  mob-wave-seconds: 10
  mob-life-seconds: 45
  max-mobs: 16
  # Points (block coords, same in every copy; verify in game)
  points:
    hourglass: [2160.0, 50.0, 64.0]
    sphinx: [2168.5, 51.0, 51.5]
    tomb: [[2147.5, 51.0, 49.5], [2149.5, 51.0, 49.5], [2151.5, 51.0, 49.5], [2153.5, 51.0, 49.5]]
    sacrifice: [[2165.5, 51.0, 50.5], [2171.5, 51.0, 50.5]]
  debug: false
```
Remove the old keys `death-penalty` and `countdown-seconds` from the jar config (read `countdown-seconds` as a fallback
for `hold-seconds` once, then ignore). Keep `coins.*` as is.

### Phase 9: map changes (runtime only, run copies only)

Never write to `C:\Users\LeonS\Desktop\Mcc\mcc15_sandsoftime\`. Everything below happens on `mcc15_sandsoftime_run_<n>`
after it is loaded, or is entities only:
1. Gauge, Sphinx, tomb labels, sacrifice altars, grave and key/chest props: **Display + Interaction entities** (Phase 3/4).
2. Sphinx look: a small statue of `BlockDisplay`s on the Sphinx point, recreated from
   `sot-1/frames/sot_hub_sphinx_timer_1966.jpg` and `sot-2/frames/04_sphinx_bank_full.jpg` (dark stone body
   `POLISHED_BLACKSTONE`, `CHISELED_SANDSTONE` paws, `BLUE_CONCRETE`/`GOLD_BLOCK` striped headdress, two `WHITE_CONCRETE`
   eyes), about 3 wide × 4 long × 4 tall (scaled down to fit between the north wall and the hall; must leave the north
   doorway x 2158–2161 free) + `TextDisplay` `§a§lBank Coins §7(20% fee)` at y +4.3. If it does not fit, use the label
   + a 1-block `CHISELED_SANDSTONE` plinth only.
3. Tomb: per slot a `TextDisplay` label; while a player is in it, spawn `BARRIER` blocks on the 4 sides at feet+head level
   (run copy, so block edits are fine) and remove them on revive; this replaces Slowness if barriers prove reliable.
4. Sand-sacrifice altars: `BlockDisplay` `CHEST` + floating `SAND` `ItemDisplay` + green `⬇` + white `2`
   (`sot-2/frames/09_sand_sacrifice.png`, `sot-1/frames/sot_sand_sacrifice_1920.png`).
5. Marker carpets: real blocks placed by players in the run copy (allowed only for marker items).
6. `EXIT` label above the portal (`TextDisplay` `§f§lEXIT`, scale 3, at 2160 57.5 86.6 facing north) if the map has
   no sign there (sot-1 `sot_hub_timer_exit_1920.png`).
7. Nothing is saved: run worlds have autosave off and are deleted after the game.

### Phase 10: README/COINS docs

Rewrite the "Sands of Time: Pyramid" section of `README.md` for the team rules (instances, team timer, deposit, Sphinx,
tomb, grave, lock-in, banked pool split), and the `COINS.md` table. Mention the [D] values.

---

## 4. Edge cases (must all hold)

| Case | Rule |
|---|---|
| 10 teams × 4 | 10 instances; per-instance mob cap 16 → ≤ 160 mobs; ~190 pickups × ≤ 3 displays per instance. `spin()` only rotates pickups within 32 blocks of an ACTIVE player of that instance (otherwise ~4,000 display updates per second). |
| Team of 3 / 2 | Same timer, same pickups, same costs. Coins: `addTeamCoins` already scales by the short-team factor; don't touch. |
| Solo tester (`SOLO:`) | Own instance; paid with `addCoins` full pool; `solo-auto-revive-seconds` applies. |
| Team with one online member of a registered 4 | Not solo (registered size 4): no auto-revive (MCC). |
| Player dies while carrying a key | Key goes into the grave; lava/void: key returns to its podium for the team. |
| Player escapes with a key | Key returns to its podium for the team (others can still use it). |
| Two teams in one instance (fallback) | Per-team `got`; pickups hidden per member; gauge shows the first team; deposits/bank/tomb use the clicker's team. |
| Everyone of a team entombed | No one can revive; timer runs out → lock-in (MCC). |
| Timer hits 0 during GRACE | Impossible (no drain in grace). |
| Deposit when full | Nothing taken; "The hourglass is full". |
| Player rejoins after lock-in | Spectator (TRAPPED). |
| Member offline at the end | The core's `addTeamCoins` pays only the side's online members (pool/4 each × short-team factor); the offline member gets nothing, like a player who left in MCC. Don't compensate. |
| Sand deposited by a player of team A in a shared instance | Goes to team A's timer (clicker's team), never the instance owner's. |
| `/mcm skipwait` | HOLD → GO now; ENDING → finish now (existing behaviour). |
| `/mcm fast on` | `FastTest.secs` on hold and end wait (existing). Grace/timer not shortened. |
| Plugin disable mid-game | `stop()` → cleanup + `PyramidWorlds.unloadAll` synchronously (delete folders on next enable via `purgeStale`). |

---

## 5. Test checklist (local test server, after a build; owner/agent runs it)

1. Template untouched: `git status mcc15_sandsoftime` / file mtimes unchanged after a game.
2. Solo start (`/mcm play sandsoftime15` alone): one run world `mcc15_sandsoftime_run_0` appears, loads without a long
   tick (watch TPS), hold 30 s with 5 cards, GO, `SAND TIMER STARTS` 0:30, then the gauge drains from 1:50.
3. Pick up sand → item in inventory (not time). Right-click the gauge → +10 s, gauge band rises; at 2:00 "full".
4. Ticks: every 10 s; deeper at 30 and 20; every second under 10; no action-bar timer.
5. Coins: stack adds to YOUR COINS; Sphinx banks 80 %; exit banks 100 % and spectates; BANKED TEAM COINS updates.
6. Death by mob: grave at the death spot with 80 %, player in tomb slot, can't move; solo auto-revive after 20 s.
7. Death in lava: no grave; carried key reappears on its podium.
8. Two players on one team: one dies, the other right-clicks the tomb with 1 sand → revived at the start; grave pickup by
   the teammate gives the coins/items.
9. Lock-in: let the timer hit 0 with one player inside and one escaped: inside → LOCKED IN, carried lost; escaped's bank
   kept; Sphinx and exit refuse after lock-in.
10. Chest with key: tier ≥ 1 prints `[Team] opened a vault!` to everyone; coins are carried, not banked.
11. Two teams: two run worlds, independent timers, a pickup taken by team A still exists for team B.
12. End payout: team of 4 banks 1,000 → each member +250 × multiplier (core chat), solo banks 300 → +300.
13. Disconnect inside and rejoin: back at the same spot with the same coins/items/health and 5 s resistance; disconnect
    then lock-in → TRAPPED on rejoin.
14. Staff spectator: lands in instance 0, cannot fly out of the arena box.
15. 10 teams (bots or fake sides via 40 solo testers with `instances.max: 10`): all instances load during PREPARING,
    TPS ≥ 18 during play, cleanup deletes all run folders within ~10 s of the end.
16. `/reload`-free restart: stale `mcc15_sandsoftime_run_*` folders are deleted on enable.

---

## 6. Uncertain points (defaults chosen; do not block on these)

- Initial value 1:50 vs 2:00: wiki main text says 2:00, trivia says 1:50 after grace (min run 2:20). Chosen 1:50 start,
  2:00 cap [W][?].
- Banked coins on lock-in: **resolved** — carried lost, banked kept (MCC 17 POV frame 000027 shows Banked Team Coins 894
  after lock-in).
- Grave split: "−20 %" on death [W] + "drops at the death spot, recover it" [G] → grave holds 80 % [I].
- Sand sacrifice payout: unknown, 25 base [D].
- Vault ↔ map tiers: this map has no coloured vault doors; the map's own key tiers stay. Gold/diamond/netherite chests
  count as "vaults" for the global announcement [D].
- MCC hold is 1:30; chosen 30 s [D].
- Marker colours per member [D]; regen out of combat [D].
- Party map rules (Bedrock, 2024) were per-player and casual (survive 2:00, escape via the portal; sources: Destructoid,
  Sportskeeda); they are **not** the target. The target is Java MCC rules on this map.

---

## 7. Files touched

| File | Change |
|---|---|
| `PyramidGame.java` | Orchestrator: phases PREPARING/HOLD/GRACE/PLAYING/ENDING, teams/instances, handlers, HUD, scoring |
| `PyramidMap.java` | `load()` → template check only; keep spots/anchors parsing |
| `PyramidWorlds.java` (new) | copy/load/unload/purge run worlds |
| `PyramidInstance.java` (new) | per-world state |
| `PyramidTeam.java` (new) | team timer, banked pool, got-set |
| `HourglassGauge.java` (new) | physical gauge displays |
| `SandsOfTimePlugin.java` | `purgeStale` at enable; stop creating `mcc_sandsoftime` |
| `Items.java` | reuse `sand(n)`; add `marker(color)` |
| `src/main/resources/config.yml` + `plugins/McmSandsOfTime/config.yml` | `pyramid:` block (§3 P8) |
| `README.md`, `../COINS.md` | docs |

---

## 8. Reference images (open the full files; recreate, don't invent)

Paths are relative to `game-plugins/research/mcc_archive/sands_of_time/`.

| Feature | Images |
|---|---|
| Pyramid map layout (this map, read from the template, read-only) | `mcc_audit/map_slices/slice_y47.png`, `slice_y51.png` (hub level), `slice_y43.png`, `slice_y39.png`, `slice_y55.png`, `blocks_summary.txt` |
| Hourglass gauge (look, bands, numerals, deposit arrow) | `sot-2/frames/01_hub_overview_exit_timer.png`, `02_timer_gauge.png`, `03_timer_gauge_crop.png`, `sot-1/frames/sot_hub_timer_closeup_1920.png`, `sot-1/frames/sot_hub_timer_exit_1920.png` |
| Sphinx + "Bank Coins" | `sot-2/frames/04_sphinx_bank_full.jpg`, `05_sphinx_crop.jpg`, `sot-1/frames/sot_hub_sphinx_timer_1966.jpg` |
| Exit portal + EXIT sign | `sot-2/frames/06_exit_portal_crop.png`, `sot-1/frames/sot_hub_timer_exit_1920.png`, `sot-1/frames/011657_sot_start_portal.jpg` |
| Tomb / entombed player | `sot-2/frames/10_death_tomb_crop.png`, `sot-1/frames/sot_tomb_niches_1920.png` |
| Sand sacrifice altar | `sot-2/frames/09_sand_sacrifice.png`, `sot-1/frames/sot_sand_sacrifice_1920.png` |
| Vault door / payout / announcement | `sot-2/frames/07_gold_vault_door.png`, `26_green_vault_payout.png`, `47_chat_vault_announcement.png` |
| Key podium / key item | `sot-2/frames/21_green_key_podium.png`, `23_gold_key_altar.png`, `49_thumb_golden_key_pickup.jpg` |
| Start cards (exact copy) | `sot-2/frames/30_start_card_teamwork.jpg`, `31_start_card_banking.jpg`, `32_start_card_vaults.jpg`, `33_start_card_tips.jpg`, `34_start_card_timer_rules.jpg`, `38_chat_start_card.png` |
| Boss bars | `sot-2/frames/36_bossbar_game_starting.png`, `37_bossbar_sand_timer_starts.png` |
| Sidebar Your/Team/Banked coins | `sot-2/frames/39_sidebar_mcclive_coins.png` |
| Kit / hotbar / markers | `sot-2/frames/29_hotbar_kit.png`, `42_hud_kit_coins.jpg`, `50_marker_blocks_blue_path.png` |
| Coin pickups | `sot-2/frames/41_coin_pickup_12.jpg`, `43_coin_pickup_24.jpg`, `46_creeper_coins.jpg` |
| Mobs | `sot-2/frames/44_husk_blaze.jpg`, `18_lava_room_skeleton.png` |
| **This map's own hourglass** (2 tubes, bands, numerals; Bedrock entity, lost in conversion → rebuild as displays) | `mcc_audit/frames/000610_party_hourglass_gauge_two_tubes.jpg` |
| This map's hub at the start (label, braziers, start area) | `mcc_audit/frames/000000_party_hub_start_hud_sandsoftime_label.jpg` |
| This map's treasure chest + key podium props (what `chest`/`key` pickups looked like) | `mcc_audit/frames/000210_party_treasure_chest_over_lava.jpg`, `000420_party_key_podium_lava.jpg`, `000530_party_lava_grate_key_podium.jpg`, `000200_party_key_collected_toast.jpg`, `000020_party_chest_already_opened_coins.jpg` |
| This map's corridors (for marker/grave placement sanity) | `mcc_audit/frames/000320_party_glyph_frieze_corridor.jpg`, `000150_party_diamond_window_corridor.jpg`, `000550_party_iron_bars_cells.jpg`, `contact_party_run_every10s.jpg` |
| Party end screen (NOT MCC; reference only) | `mcc_audit/frames/000620_party_complete_screen_escaped.jpg` |
| Deposit feedback + MCC sidebar + team status icons (top right: one icon per player, person = inside, exit arrow = out) | `mcc_audit/frames/000012_mccp23_sand_added_to_timer_hub_sidebar.jpg`, `000030_mccp23_locked_in_coins_zero_status_icons.jpg` |
| Lock-in cage + exact chat line | `mcc_audit/frames/000024_mccp23_locked_in_cage_chat.jpg`, `000027_mcc17_locked_in_banked_team_coins_kept.jpg` |
| Sand sacrifice chest (cost 2) in use | `mcc_audit/frames/000036_mcc17_sand_sacrifice_chest_cost2.jpg` |
| Pyramid floor plans (where to put Sphinx/tomb/altars) | `mcc_audit/map_slices/slice_y51.png` (hub level), `slice_y47.png` (sunken centre) |
