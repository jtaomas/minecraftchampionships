# McmBingo - Bingo but Fast / Lockout Bingo

Two MinecraftMondayCore games in one plugin (`McmBingo.jar`):

| id | `/mcm play <id>` | name | time limit |
|----|------------------|------|------------|
| `bingo` | `/mcm play bingo` | Bingo but Fast | 10 min |
| `lockout` | `/mcm play lockout` | Lockout Bingo | 12 min, or earlier once all 25 squares are claimed |

Design research (item pools, card weighting, world generation): `../research/bingo_design.md`.

## World
- A new survival world `mcc_bingo` with a random seed is generated when the server starts (the old `mcc_bingo` folder is deleted first, and only that exact folder is ever deleted). Each game is played in a fresh, never-visited area of it, 4096 blocks further east each time, with a 1200-block world border.
- **13 small biomes per area.** The world uses the plugin's own biome provider on top of the vanilla terrain generator. Each area has 13 chosen biomes laid out as cells: 4 inner cells meet at the start point, and 9 outer cells reach the border. Each area takes one biome from each of these families: plains/meadow, oak or birch forest, dark forest, taiga, desert, badlands, snowy, jungle/bamboo, swamp/mangrove, cherry grove or mushroom fields, and savanna. Two extra biomes are added on top.
  - Water stays where the vanilla terrain puts it: oceans, rivers and beaches, recoloured to the climate of the cell they are in (frozen, cold, lukewarm or warm ocean).
  - Underground, one inner cell has lush caves below it and one outer cell has dripstone caves. There is no deep dark, so there are no ancient cities.
  - The area centre is chosen on land, preferably with water within 450 blocks.
- **Structures: every overworld structure, in every area.** Placed with the vanilla `/place structure` command while the game is preparing, one per tick, on land samples of the plan (a matching biome cell when there is one, else any land; if vanilla refuses a spot the game nudges it by whole chunks):
  - 2 villages of different variants (plains, desert, savanna, taiga, snowy, by biome), pillager outpost, desert temple, jungle temple, witch hut, igloo, woodland mansion, trail ruins, ruined portal (variant by biome)
  - shipwreck (beached on a beach, else at sea), ocean monument, ocean ruins (cold or warm), buried treasure: only where the area has beach or ocean (the plan checks the census)
  - mineshaft (plus a badlands mineshaft in a badlands cell), stronghold, trial chambers, ancient city. These are underground and are placed under big surface sites (stronghold and ancient city under the villages, trial chambers under the mansion, mineshaft under the ruined portal) so their chunks are loaded anyway; with no suitable host they get a spot of their own.
  - Planned in `AreaLayout.placeAll`; about 17 to 18 sites per area. Area centres prefer a spot with open sea within 350 blocks, so on real terrain (100 areas, seeds 12345 and 999) the monument is planned in 86 to 87 % of areas, ocean ruins 93 to 95 %, shipwreck 93 to 97 %, buried treasure 78 to 80 % (needs a beach), the rest 94 to 100 %; a structure whose water or biome is missing is simply left out of that area and its squares are not drawn. Vanilla also still adds its own mineshafts and other structures. The footprint of a site is loaded before it is placed (`AreaLayout.RADIUS`, measured on a scratch server: ancient city and stronghold 8 chunks, village, mineshaft, trial chambers 6, mansion 5, ...); if vanilla still reports an unloaded chunk (a mansion can reach 8) the game grows the radius by 2, loads and retries.
  - The card book lists every placed structure (icon, name, arrow, compass word, distance, coordinates; underground ones marked), 5 per page nearest first, in the right-hand column; click the map in the left column to flip pages. Layout (owner 2026-12-18): menu column, empty gap, the 5x5 card, empty gap, structures. Square tooltips no longer show a How/Where line.
  - **Card map (offhand):** every player gets a Bingo Card Map in the off hand at the start (MCC's Bingo Card since MCC 34): the whole card on one map, a yellow coin bar on top of each square that shortens as teams complete it, item textures (baked from the vanilla 1.21.1 client by tools/make_card_icons.py into card_icons.png), challenges as short text, quantities in the bottom-right corner, a green check for your team's squares (Lockout: other sides' claims in their colour with a cross). It can move between off hand, hotbar and inventory but never into a container, item frame or the ground; it is kept on death and given back if lost. The buried treasure is listed with its chest column (block 9,9 of its chunk, under the sand: dig down), because the Heart of the Sea square needs it.
  - Structure squares (BingoItem, tags `s:<kind>`): village (9 squares), ruined portal, mineshaft, desert temple, jungle temple, outpost, igloo, monument, trial chambers, mansion, ancient city, trail ruins, stronghold, buried treasure (see BINGO_ITEM_POOL.md); about 4 squares per card need a structure. Squares only use structures that were really placed, so every card square is obtainable.
- **Warm-up.** About 1250 chunks (start plus all sites) are needed per game. While the lobby or the previous game runs, the plugin generates the next area's chunks in the background and holds them with plugin tickets until that game has started (`world.warm-next-area`), so a game starts without waiting for world generation (about 70 to 100 s on a cold start otherwise). On a scratch server (15 chunks/s with the cave pack) the placement phase of a warmed game took 3 s.
- **Bigger caves (datapack, Bingo world only).** `datapack/bingo_caves` (rebuild with `datapack/build_pack.py <generated vanilla worldgen dir>`, zip shipped as `src/main/resources/bingo_caves.zip`) adds its own noise settings `bingo:caves` (a copy of the overworld settings with a larger cheese-cave offset and wider spaghetti and noodle caves, via four copied density functions) and re-points the vanilla `large_biomes` world PRESET at them. The plugin creates `mcc_bingo` with `WorldType.LARGE_BIOMES` only while the pack is active; every other world uses the normal overworld preset and is untouched, and without the pack the Bingo world is a normal world. Biomes come from the plugin's provider, so biome sizes do not change. Ore features, structure sets and carvers are not touched (carvers and structure sets are global, so they cannot be Bingo-only). A `FloatCleaner` populator deletes stray rock or ore with air on all six sides. On the scratch server (seed 4242, 25x25 chunks, same seed in a normal world and in the pack world): 2.6x the underground air (2.81 M against 1.08 M blocks), 220,677 ore blocks against 246,279 (10 % fewer, no ore feature was changed; the extra caves just eat some), 1 floating ore against 0 before the cleaner.
- **Big caves everywhere.** Cave systems are dug as chunks generate (`ExtraCaves`, a world populator). About 6 % of chunks (one in 17) start one, so there is always one within a minute or two of walking. Each system is a big cavern room (5 to 8 overlapping ellipsoids of 10 to 17 blocks of radius, flat floor), 2 to 4 long wide tunnels (3 to 5.5 blocks of radius, 110 to 180 blocks long, some branching, most ending in a second room) and on average 1.4 surface entrances: ramps about 8 blocks wide that follow the terrain down and end in the cavern, so every entrance this generator makes leads into a big cavern. Vanilla caves are still there. Only natural ground blocks are replaced (never trees, structures or ore), and a block is left alone when water or lava is in or next to it. Measured on 1024 chunks (seed 1234): 1.9x the cave air of before (3464 against 1821 blocks per chunk), 1.95x the surface entrances per land chunk (10.7 against 5.5 per 100), and 44 % of all entrances lead into a cave of 8000+ blocks (15 % before). The populator costs about 6.4 ms per chunk on a world-gen thread (0.65 ms before); preloading a game area takes about 3 s longer.
- **Ore on the walls.** Vanilla ore that the new caves cut open is thinned (about half of the iron, copper, coal, redstone and gold is turned back into stone, 3 in 4 of the diamonds), and a few veins are added on the walls (iron most, then coal and copper, a little gold, redstone, lapis, and diamonds only below y -8). The result is about 1.5 to 2x vanilla's exposed ore per cave wall (`world.cave-ore-scale` scales it). Iron is found within a minute or two of walking in any big cave, not a stack at once, and diamonds stay rare and deep.
- Preparing: the chunks around the start and the structure sites load asynchronously while players wait in the lobby. The structures are then placed and the card is drawn. After that everyone is teleported and the countdown starts. The area plan (biome census and sites) is computed in the background before the game, from noise only.

## How it plays
- All sides start together at one shared start point, spread over a few blocks.
- **Kit:**
  - unbreakable **netherite** pickaxe, axe and shovel (Efficiency III; `kit.tool-efficiency`), as MCC's "enchanted netherite tools"
  - permanent Speed I and **Saturation** (no food needed; `kit.cooked-beef` is 0). MCC's elytra and rockets are left out (owner 2026-12-18).
  - the **Cave Finder** (a compass)
  - the **Bingo Card** (a knowledge book)
- **Card:** every side has the same 5x5 card.
  - Bingo: 12 easy, 7 medium, 4 hard and 2 very hard squares (MCC's measured spread, `MCC_COMPARE_2026-12-16.md`).
  - **Challenges** (MCC 34+): 10 of the 25 squares are challenges (`card.challenges`), spread over the tiers like the mix, e.g. Touch Bedrock, Tame a Horse, Fill a Composter, Hook another player with a Fishing Rod. Pool and detectors: `BingoItem.CHALLENGES`, `ChallengeTracker`. A challenge counts for the side the moment one member does it (counters such as "Strip 20 logs" are per player); it is never lost. A challenge that needs a biome, structure or mob is only drawn when the area has it.
  - **Item mix** (MCC: mostly crafted items): at most 3 raw gathered items (`card.max-raw-items`), at most 1 item that needs a structure (`card.max-structure-items`), and up to 2 quantity squares such as "3x Glass Bottle" or "20x Snow Block" (`card.max-quantity-squares`; held at once, counted over the whole inventory).
  - Lockout: 6 easy, 10 medium, 6 hard and 3 very hard items (disabled; not retuned).
  - Tiers are honest for a 10-minute game with 4 players pooling items. A biome item (a flower, a sapling, sand) is easy only when its biome is within about 220 blocks of the start, and one tier harder otherwise.
  - At most one item per group appears on a card (Fetchr-style categories, for example one village item and one jungle item).
  - At most 2 squares can be made from wood alone.
  - Biome-, structure- and mob-specific items are twice as likely to be picked as generic ones.
- **Mob items:** Slimeball, Sticky Piston, Lead, Rabbit's Foot, Ender Pearl, Axolotl Bucket, Pottery Sherds, and Emerald Block were removed from the pool so 10-minute runs stay achievable without pure RNG.
- **Obtainability:** every pool item declares what it needs, such as biomes, a structure or the mobs of a biome. A card only uses items whose needs are met by this area's actual biomes and placed structures. Nether and End items are never used, because portals are disabled. Each card square shows its difficulty, its point value and where to find the item.
- An item counts as soon as it is in a side member's inventory (checked every 0.5 s).
- **Card menu:** right-click the card in your hand, or click it anywhere in your inventory. The card cannot be moved, dropped or swapped. The menu shows the scoring, the structures, the biomes in the area, teleports to the start and to teammates (45 s cooldown; only while the game is running, blocked for 8 s after PvP damage, and every refusal says why in chat), and every square's status and value.
- **Cave Finder:** right-click it to scan the loaded chunks around you (13x13 chunks, about 200 blocks across, off the main thread) for **big** caves only: a connected cave of at least 6000 air blocks. It points to the nearest *entrance* of a big cave (a ramp, sinkhole or cliff mouth), or to the cave itself if none has an entrance in range; standing inside a big cave it shows the nearest way out. The action bar shows the distance, the direction, how far above or below you the target is and how deep the cave lies below the surface; the compass needle points there and a short particle trail leads the way. Cooldown 20 s. It does not count as a Compass for the card, and it cannot be crafted into a map.
- **`/top`:** teleports you to the highest block above you, but only when something is above your head. Cooldown 30 s. It is blocked for 8 s after you take PvP damage, and teleports from the card are blocked during that time too.
- **Rules:**
  - PvP is on between sides; friendly fire is off; no damage during the countdown.
  - Keep inventory and keep XP; nothing drops on death, so a kill gives no items. Kills give no points (configurable).
  - Immediate respawn at the shared start, or at your own bed or anchor if it is inside the current border.
  - Hunger on. Natural mob spawning is on: animals and hostile mobs, on the surface and in caves. No phantoms.
  - Time runs (day-night cycle) from sunrise (time 0) at the start of each game. A 10-minute Bingo game ends around dusk; Lockout (12 min) gets a short stretch of night.
  - Clear weather; portals disabled.
  - Sleeping is vanilla: the night is only skipped if every player in the world sleeps (`playersSleepingPercentage` 100).
  - Deaths to mobs are handled like PvP deaths: keep inventory and XP, nothing drops, and respawn at the start or at your own bed or anchor inside the border.
  - Why mobs were missing before: the server's `server.properties` has `spawn-animals=false` and `spawn-monsters=false`. Bukkit applies these to every world as spawn flags, so the plugin now sets this world's spawn flags (and the `doMobSpawning` gamerule) itself.

## Scoring (given to every online member of the side)
Values per tier: easy, medium, hard, very hard.

**Bingo but Fast**
- Square (item or challenge): the same coins for every square (`coins.bingo-tier`, MCC pays every square the same), scaled down by `coins.bingo-placement-percent` for later sides.
- Line (row, column or diagonal; 12 in total): +12 each for your first 4 lines, then +6 (the config pays the MCC values: 200 for each of the first 4 lines, 100 for the others, as team pools of which each member gets a quarter). Completing a line is announced: a gold **LINE!** title with the coins each member gets, a sound and a particle burst for the team, a chat line for everyone, and the card menu marks it (gold blocks under a finished column, a star on every square of a finished line or row, and a Lines item listing all 12 with their progress).
- Full card: +30. The game ends early once every remaining side has a full card. A side with a full card becomes spectators (above the start, kept within 320 blocks) until the game ends.
- A typical card is worth 138 points if a side finds every square first. The old flat scale (6 for first) gave 150. A realistic top run is about 15 squares plus 1 or 2 lines, roughly 70 to 100 points.

**Lockout Bingo**
- Claiming a square (the first side to obtain it): 5 / 8 / 12 / 16 points. Nobody else can get it after that.
- Owning all 5 squares of a line: +15.
- Final placement by squares claimed: 1st +20, 2nd +12, 3rd +6 (ties share the higher place).
- All 25 claims on a typical card add up to 230 points, split between the sides. The old flat 8 per claim gave 200.

## Config (`plugins/McmBingo/config.yml`): defaults, not researched
These are sensible defaults chosen by us, not values taken from research. Adjust them after playtesting.
- card mixes, the wood-only cap and the card teleport cooldown
- tier points, placement percentages, line, full-card and placement bonuses, and kill points (0)
- `/top` cooldown (30 s), the combat block on or off, and the combat time (8 s)
- Cave Finder cooldown (20 s) and scan radius (`cave-finder.scan-radius-chunks`, 6)
- cave systems per chunk (0.06), entrances per system (1.4), ore scale (1.0); these three apply at the next server start
- steak count (64)
- mob spawning on/off, day-night cycle on/off, and the start time of day (default 0 = sunrise)
- whether to place structures, the extra-cave chance (0.06 per chunk) and the entrance share (0.3); these two take effect at the next server start
- `world.cave-datapack` (default on: install and use the bigger-caves pack), `world.clean-floating-blocks` (on), `world.warm-next-area` (on); take effect at the next server start. The pack itself needs one restart to load, so copy `bingo_caves.zip` into `<main world>/datapacks/` before the first restart with this jar
- `debug-timing`: logs the preload, card, teleport and cave-scan timings
- Also chosen by us: the biome families, the 13-cell layout, the cave-biome placement, structure distances, 4x4x4 cave cells with ≥36 air and 6000 air blocks for a big cave in the Cave Finder, the cave system sizes and ore thinning shares, and all item tier assignments (checked against Extremelyd1's tier list).

## Offline check
`com.mcm.games.bingo.CardCheck` (in the jar) plans 500 random areas on synthetic terrain and generates 4 cards for each. It verifies that every card has 25 distinct squares, that every requirement is met by that area's biomes and structures, that no group repeats, that the wood cap holds, that the tier mix is right and that every site is inside the border. Last run: 500 areas, 2000 cards, 0 failures; all 222 pool items appeared; 18.3 structure sites per area on synthetic terrain (mean 1240 chunks to load, max 1528); 4.1 structure squares per card; 9 to 13 surface biomes present per area (13 in 68 % of areas).
Run it with `target/classes`, the paper-api jar, guava 32, adventure and jetbrains-annotations on the classpath.

## Known limitations / not verified without a live server
- The world generation with the custom biome layout, `/place structure` from the plugin (including its success detection from the command feedback) and the extra-cave populator were compiled against the API but have not run on a server yet. Check the log line `Bingo area N at x,z: ...` and the `placed ...` lines at the first game.
- Placing a village stalls the main thread for one tick, measured at 1-2 s in the bot test, while players are still in the lobby. It is a single vanilla `/place` call and cannot be split cheaply, so it was left as is.
- The preparing phase loads about 250 chunks (start plus structure sites), which takes longer than before. There is a 60 s timeout; structures whose chunks are not loaded in time are skipped, and their items are left off the card.
- Items are detected in inventories only, not in chests. Handing an item to another side also counts for that side.
- If Windows still has region files locked after an unload, deleting the old world fails. It is retried at the next server start.
- Late joiners and rejoiners spectate inside the bingo world, kept within 320 blocks of the start area.

## Admin testing
- `/mcm skipwait` ends the start countdown (GO within half a second).
- `/mcm skip` does nothing: Bingo is a single round.
- `/mcm fast on`: the start countdown is at most 1 s. The game length is not shortened.
