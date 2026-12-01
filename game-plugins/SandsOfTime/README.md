# Sands of Time (McmSandsOfTime)

Classic generated-dungeon mode (`sandsoftime`, no longer registered; the Pyramid below is the live game). Requires MinecraftMondayCore 3.1.0, Paper 1.21.1.

## How it plays
- Each side (team or solo player) gets its own copy of the same generated sandstone dungeon in the world `mcc_sandsoftime`. The dungeon is a 5x5 grid of rooms joined by a randomized maze with a few loops. It is rebuilt from code every game.
- You start in the **hub**. It has the **hourglass** (the physical sand level shows your remaining time), the **Sphinx** (bank), the **Revive Shrine**, and the **EXIT** alcove.
- The hourglass starts at 2:00 and holds up to 2:30. It is paused for the first 20 s, then drains 1 s per second. Each **Sand of Time** you find adds 10 s: right-click the hourglass while holding it. It ticks every 10 s and every second for the last 10.
- Rooms:
  - **Treasure**: loose gold, sometimes gear (iron sword, helmet, boots, chainmail, shield, golden apple).
  - **Sand**: lots of sand.
  - **Husk rooms**: husks spawn the first time you enter.
  - **Dart traps**: pressure plates fire arrows from dispensers in the walls.
  - **Crumbling floor pits**: the gold sits on tiles that collapse into lava shortly after you step on them, then reform after 6 s.
  - **Red key room**: kill the husk guardians to open the iron cage and get the Red Key.
  - **Gold key room**: lava parkour to a pedestal.
  - **Green key**: lying somewhere in the dungeon.
  - **Vaults** (Red, Green, Gold): dead-end rooms behind coloured concrete doors with coloured wall markings. Right-click the door holding the matching key. Vaults hold gold blocks.
- Gold is worth more the deeper the room: base value × (1 + 0.25 × rooms from the hub). Nugget = 1, ingot = 5, block = 25 base.
- **Banking**:
  - Right-click the Sphinx to bank everything you carry, minus a 20% fee.
  - Or walk onto the EXIT pad to bank 100% and get the escape bonus. You become a spectator and can't go back in.
- **Dying** (husks, darts, lava, void) loses all unbanked gold and the sand you carry. Keys go back to where they were found. You wait in a glass cage in the hub until a teammate offers 1 sand at the Revive Shrine, or for 20 s.
- If your side's hourglass runs dry, everyone still inside is **trapped**: they lose their unbanked gold and become spectators.
- The whole game is capped at 8 minutes, after which all dungeons seal (everyone still inside is trapped). It ends early once every side is out.
- Each player can place up to 24 team-coloured carpets to mark a trail. Players can't damage each other.

## Scoring (real MCC coins; config `coins.*`, see `../COINS.md`)
- MCC: the coins you bank (Sphinx, 20% fee) or walk out with (EXIT, 100%) are exactly the coins you earn: 1 gold coin = 1 coin.
- MCC 8+: a team's banked coins are split evenly amongst its online players at the end of the game.
- No escape bonus and no placement bonus (MCC has neither; `coins.escape-bonus` / `coins.placement` are house options).
- The core multiplies everything by the event multiplier.

## Sidebar / HUD
- Sidebar: each side's hourglass time (`*` = paused) and banked coins, sorted by coins (top 5–6 sides).
- Action bar: your own timer, carried and banked coins, and sand count.
- Boss bar: the 8-minute hard cap.

## Known limitations
- Dungeons are spaced 100 blocks apart (8 per row). 40 solo sides means 40 dungeons. At game start the dungeon chunks are loaded asynchronously, then the dungeons are built in small jobs with a ~12 ms budget per tick while everyone waits on the holding pad (a few seconds at most). Set `debug-timing: true` in `plugins/McmSandsOfTime/config.yml` to log the time per build tick.
- The world folder is deleted and recreated on each server start. Between games, dungeons are cleared over a few ticks.
- MCC's 2-player blue puzzle key and the "sand sacrifice" mechanic are not implemented.
- The hourglass sand is a 3x3x2 bulb, so the visual is coarse. The exact time is on the sidebar and action bar.
- Husks can wander out of their room.
- Late joiners are left to the core's default (spectator).

## Admin testing
- `/mcm skipwait` ends the start countdown (the hub barriers drop now) or the results wait.
- `/mcm skip` does nothing: Sands of Time is a single round.
- `/mcm fast on`: the start countdown and the results wait are at most 1 s. The hourglass grace and the game length are not shortened.

# Sands of Time: Pyramid (`/mcm play sandsoftime15`)
The MCC x Minecraft 15th Anniversary Party map, converted to Java, played with the **Java MCC (Noxcrew) team rules**
(plan and evidence: `PLAN_MCC_SANDS.md`; research: `../research/mcc_archive/sands_of_time/`). This is the only game the
plugin registers; the generated-dungeon mode above stays in the source but is not loaded. Map by Noxcrew/Mojang.
`D` = default chosen without evidence (tune after playtesting), `OURS` = not MCC.

## Worlds
- Template folder `mcc15_sandsoftime/` in the server root (not in git; rebuild: `tools/pyramid/`). It is **never loaded
  and never written**: the plugin only checks that `level.dat` exists.
- At game start every team gets its own run copy `mcc15_sandsoftime_run_<n>` (MCC: "teams enter their own dungeons").
  The copy (9.3 MB each, uid.dat/session.lock skipped) runs on one I/O thread while players wait in the lobby
  ("Preparing the pyramids..."); then one world is loaded per tick, its 110 map chunks load asynchronously with plugin
  tickets, and one copy per tick is filled with pickups and props. Autosave is off.
- Run worlds are unloaded and deleted 5 s after the game ends; leftovers of a crash are deleted at plugin enable.
- More sides than `pyramid.instances.max` (12): sides share copies round-robin (testing fallback: per-team pickups,
  hidden per member; the gauge shows the first team's time).

## How it plays
- **Start**: 30 s hold (`hold-seconds`, D; MCC 1:30) in your copy's waiting room with the 5 MCC tutorial cards in chat
  (Teamwork, Banking, Vaults, Extra Tips, Timer), `GAME STARTING IN`, a 3-2-1, then GO at the hub start. The boss bar
  shows `SAND TIMER STARTS` for the 30 s grace, then disappears.
- **Team sand timer**: one per team. 30 s grace (no drain), then 1:50, cap 2:00. There is **no timer on the HUD**
  (MCC): read the physical hourglass on the hub pedestal (two tubes, red/orange/yellow/green 30 s bands, numerals
  30/60/90/120) and listen: a drum every 10 s, deeper at 30 s and 20 s, every second under 10 s.
  `pyramid.hud-timer: true` adds an action-bar timer (testing/accessibility).
- **Sand of Time** is a carried item. Hold it and right-click the hourglass (or its pedestal): +10 s per sand, never past
  2:00 ("The hourglass is full"; extra sand stays in your hand). 1 sand revives a teammate; 2 sand at one of the two
  **sand sacrifice** chests beside the Sphinx gives 25 carried coins (D), once per altar per team.
- **Coins** are carried: stacks 5/20/30, treasure chests 50/100/200/400 (the map's iron/gold/diamond/netherite keys,
  key consumed), mob kills 3. Keys are team items: any teammate may carry and use them. Opening a gold, diamond or
  netherite chest prints `[Team] opened a vault!` to everyone.
- **Banking**: right-click the **Sphinx** (north platform) to bank everything you carry minus a 20 % fee and stay
  inside, or walk out through the purple **exit portal** behind the start to bank 100 %; you cannot return (spectator).
  Keys you escape with go back to their podium for your team.
- **Death** (mobs, lava, falls): you are **entombed** in a niche under the Sphinx (frozen, invulnerable). You leave a
  **grave** where you last stood with 80 % of your carried coins plus your sand and keys; any teammate (you too, after
  a revive) walks over it to take it. Death in lava or the void destroys the loot (keys return to their podium). A
  teammate frees you with **1 sand**: right-click your tomb (or you). You respawn at the start. No auto-revive in teams
  (MCC); a side whose registered size is 1 (solo tester) is freed after 20 s (`solo-auto-revive-seconds`, OURS).
- **Lock-in**: when the team's sand runs out its exit and Sphinx close and everyone still inside (offline players too)
  is locked in: carried coins lost, chat `[Sands of Time]: The sands of time have sunken, and you got locked in! Don't
  be so greedy next time...`, spectator in the hub (MCC's iron-bar cage: D). Banked team coins are kept.
- A team is done when nobody is inside any more. The game ends when no team is inside, or at the 20-min safety cap
  (`hard-cap-seconds`, OURS; the last 60 s show `PYRAMID SEALS IN`, then every team still inside is locked in).
- **Kit**: iron sword, bow, 16 arrows, healing potion, 32 marker carpets (slot 9; your own colour: team colour, white,
  black, light grey per member, D), team-coloured shield and leather armour. Armour podiums upgrade to iron.
  Right-click the top of a block with the marker to place it; left-click a placed marker to take it back.
- Regeneration I when you have taken no damage for 5 s (D, MCC card "Health Regeneration is increased outside of
  combat"). No PvP. Hunger off.
- **Mobs**: per copy, a wave every 10 s at the original server's anchors 10-36 blocks from an active player, cap
  min(16, 4 + 3 x players inside); evokers become husks (D), vexes blocked. Entombed players are never targeted.
- **Disconnects** (MCC 18+): leaving is not a death. Your team's timer keeps running; rejoin and you are back where you
  were with your items, coins and health (+5 s Resistance), or back in your tomb. If your team was locked in while you
  were away, you spectate.

## Scoring (config `coins.*` and `pyramid.*`, see `../COINS.md`)
- Score = **banked team coins** (Sphinx 80 % + exit 100 %). Carried coins of locked-in players are lost.
- Paid once at the end: `ctx.addTeamCoins(team, banked)` (MCC 8+: split evenly; the core pays pool / 4 per online
  member and applies the short-team factor). Solo sides get their whole pool. `coins.split-banked-evenly: false` pays
  each player what they banked themselves. No escape or placement bonus (MCC); `coins.escape-bonus` /
  `coins.placement` are house options.

## HUD
- Sidebar: one line per team, sorted by banked coins: `Team N · INSIDE n / OUT / LOCKED` (top 5 + "+k more" over 6).
- Per-player block under it (core 3.8.0+): `YOUR COINS`, `TEAM COINS` (carried by the team inside), `BANKED TEAM
  COINS`, then one line per teammate (inside, entombed, escaped, locked in, offline icons).
- Action bar: carried coins and sand count; entombed / out status. Deposit feedback `Sand was added to timer`.

## Hub props (display + interaction entities on the run copy; points in `pyramid.points.*`)
- Hourglass gauge on the pedestal (2160 49.5 64): the map's own two-tube prop, rebuilt (it was a Bedrock entity).
  Bands are 1.8 blocks (not 2.0) because the hub ceiling is a slab at y 57.5 right above the pedestal.
- Sphinx (2168.5 51 51.5, facing south): dark stone head/body, white eyes, striped sandstone headdress, blue cushions,
  `Bank Coins` / `20% Fee`. Tombs: 4 niches west of the north doorway (x 2147.5-2153.5, z 49.5) with an orange glyph
  panel; barrier blocks close an occupied niche. Sacrifice chests at 2165.5 and 2171.5 (z 50.5) with a floating sand
  block, green arrow and `2`. `EXIT` over the portal.
- All points were read from the template's blocks; verify in game and move by config if a prop blocks a doorway.

## Admin testing
- `/mcm skipwait`: hold -> GO now; results wait -> finish now. `/mcm fast on`: hold and results wait at most 1 s (grace
  and timer are not shortened).
- `pyramid.debug: true` logs copy/load/populate timings and mob spawns.
- Optional key icons: `resourcepack/staged/mcc15_sandsoftime` (trial_key custom_model_data 15001-15004).
