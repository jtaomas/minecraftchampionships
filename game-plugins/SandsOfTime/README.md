# Sands of Time (McmSandsOfTime)

Play with `/mcm play sandsoftime`. Requires MinecraftMondayCore 3.1.0, Paper 1.21.1.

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
The MCC x Minecraft 15th Anniversary Party map, converted to Java. Same plugin, second game id; the generated-dungeon
mode above is unchanged. Map by Noxcrew/Mojang (MCC x Minecraft); gameplay values follow the map's own entity data and
the GPL-3.0 reconstruction Howie114514/MCCxMinecraftReborn (logic studied only, no code copied).

- World folder `mcc15_sandsoftime/` must sit in the server root (loaded read-only at plugin enable, void generator,
  autosave off). Not in git. Rebuild: `tools/pyramid/` (Chunker 1.21.0 -> `remap.py` -> Paper `--forceUpgrade`).
- Everyone runs the same pyramid at once; every collectible is per player (hidden for you once taken).
- Hourglass 2:00 each; Sand of Time +10 s. Coin stacks 5/20/30. Keys (iron/gold/diamond/netherite) open the matching
  treasure chest (+50/100/200/400, key consumed). Armour podiums: iron chestplate/leggings/boots. Kill = +3 coins.
- Walk back out through the purple portal behind the start (exit) to keep 100%. Dying (any cause) or running out of
  time keeps 75% and you spectate. Hard cap 10 min (default, not researched). No PvP.
- Mobs: a wave every 10 s at anchors where the original server's mobs stood (zombie/skeleton/spider/husk/pillager/
  evoker; vexes blocked), 10-36 blocks from a player, cap min(48, 6 + 2 x players).
- Config: `pyramid.*` in config.yml (R = researched, D = default).
- Optional key icons: `resourcepack/staged/mcc15_sandsoftime` (trial_key custom_model_data 15001-15004).
