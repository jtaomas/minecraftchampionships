# Bingo item pool

Generated from the code by `CardCheck md=<file>` (source: `src/main/java/com/mcm/games/bingo/BingoItem.java`).
222 items in 4 tiers (76 easy, 81 medium, 54 hard, 11 very hard as listed). A card only uses items whose "needs" exist in that
game's area (biomes / placed structures).

## What the tiers mean now

The tiers are what a team of 4 that pools its items needs in the 10-minute game, with Speed I, unbreakable Efficiency II iron
tools, 64 steak, and the new caves (a big cave entrance about every 100 blocks, iron on the walls).

| Tier | What it takes | Player-minutes per item (travel included) |
|---|---|---|
| Easy | Surface, stone, wood, one furnace; a biome within about 220 blocks of the start; no cave, no iron | about 1 |
| Medium | One trip: a cave for iron, copper or mob drops, a far biome, water, a village, the ruined portal | 2.2 plain, about 1.2 once the trip is done |
| Hard | Gold, redstone, diamonds, lapis, 9+ iron, a chain of several resources, a far structure, rare mobs | 4 plain, about 2.2 once the trip is done |
| Very hard | Several of those at once: 2-3 diamonds, a gold block, 31 iron | 6.5 plain, about 4 once the trip is done |

One-off trips, in player-minutes: cave (find an entrance with the Cave Finder, walk, mine and smelt iron) 5, deep ores 3.5,
diamonds 3.5, village 3, lush or dripstone cave 3.5.

**Near / far.** Items marked "near" in the lists below are listed one tier lower: they are *easy* only when their biome lies
within 220 blocks of the start (the biome has at least 5 census samples of 24x24 blocks inside that radius) and one tier
harder otherwise. The card resolves this for each area, so a flower from a biome that is 400 blocks away is a medium square.

## Main moves from the old pool (250 items)

* **Easy to medium:** the iron items (Lantern, Chain, Stonecutter, Iron Trapdoor, Smithing Table, Tripwire Hook), Note Block,
  Rail, Copper Ingot, Lightning Rod, Cobbled Deepslate, Deepslate, Tuff, Arrow, Bone, String, Rotten Flesh, Bow, Loom, Milk
  Bucket, Dried Kelp, Sugar Cane, Cartography Table, Light Blue Dye: they need a cave, a mob, iron or water.
* **Medium to hard:** everything with gold (Gold Ingot, Golden Shovel, Golden Sword, Clock), redstone (Compass, Repeater,
  Piston, Redstone Block, Detector and Activator Rail, Dispenser), Iron Block, Copper Block, Cut Copper, Book, Bone Block,
  Crossbow, Brush, Flower Pot, Decorated Pot, Beetroot Soup, Hay Block, Carrot on a Stick.
* **Hard to very hard:** Golden Helmet, Powered Rail, Anvil (31 iron), Gold Block, Diamond Pickaxe, Sword and Hoe, Obsidian.
* **Biome items:** every sapling, flower, crop, sand and animal item is easy only when its biome is near the start (see above).
* **Removed** (unreliable in 10 minutes, or too many steps): Apple and Golden Apple (0.5 % leaf drop), Egg, Cake, Pumpkin,
  Jack o'Lantern, Pumpkin Pie, Emerald, Enchanting Table, Wolf Armor, Armadillo Scute, all geode items (Amethyst Shard, Block,
  Calcite, Spyglass, Tinted Glass), Bookshelf, Lectern, TNT Minecart, Firework Rocket and Star, Fermented Spider Eye, Target,
  Pink Glazed Terracotta, the concretes, Brown Banner, Gray, Purple, Magenta, Cyan and Lime Dye, Mud Bricks, Packed Mud,
  Cookie, Map, Writable Book, Suspicious Stew, Leather Horse Armor, Dried Kelp Block, Copper Door, Grate and Chiseled Copper,
  Chiseled Tuff, Deepslate Tile Wall, Pink Wool, White Stained Glass, Raw Gold Block, Lapis-dye crafts.
* **Added:** easy Polished Andesite, Charcoal, Torch, Campfire, Furnace, Smoker, Coarse Dirt, Cobblestone Wall, Barrel (Armor
  Stand and Smoker moved down from medium); medium Bucket, Shears; Bread and Bell now need the village.

## Card mix and the expected squares per team

Config `card.bingo-mix`: **13 easy, 7 medium, 4 hard, 1 very hard** (was 9 / 10 / 5 / 1). At most 2 wood-only squares, at most one
square per group, every square satisfiable in the area (checked for 500 areas, 0 failures).

The estimate is a budget model, not a measurement: a team of 4 has 40 player-minutes, but start-up (spreading out), deaths,
searching and not knowing the card cost much of it, so a normal team gets about **22 useful player-minutes** and a top team
about **32**. Each square costs the player-minutes in the table above, plus the one-off trips (one cave trip pays once for every
iron, copper or mob square on the card). A team is assumed to plan perfectly (cheapest squares first, best set of trips), with
its budget varying log-normally (sigma 0.2).

By hand, a normal team: 22 useful minutes = the cave trip (5) + 13 easy squares at about 1 minute (13) + about 3 medium squares
at 1.2 to 2.2 minutes (4): that is about 16 squares. A top team has 32 minutes: the cave trip (5) + deep ores (3.5) + 13 easy
(13) + 7 medium (about 8) + 1 or 2 hard (about 3): that is 20 to 22 squares. The 25th square would need every one of the 40
minutes spent perfectly: the 4 hard squares and the very hard one alone cost about 15 beyond the trips.

500 areas, 1000 Bingo cards (`CardCheck`), 9 budget draws per card:

| Team | Squares (mean, p10 / p50 / p90) | Lines | 20 or more squares | Full card |
|---|---|---|---|---|
| Normal (22 minutes) | 16.4 (14 / 17 / 18) | 1.3 | 0 % | 0 % |
| Top (32 minutes) | 19.7 (18 / 20 / 22) | 3.4 | 51 % | 0 % |
| All 40 minutes useful (not realistic) | 21.6 (19 / 22 / 24) | 5.8 | 90 % | 1.1 % |

The model is optimistic: with the old card and a cave trip that costs 14 minutes (the owner could not find iron) the same model
gives 13 squares, and the owner saw about 10. So read it as "normal about 15, top 20 to 22, 25 out of reach". Lines are counted
for the cheapest squares, not for lines on purpose, so teams that play for lines get a few more.

## Structures (every overworld structure is in every area)

Each game area gets one of every overworld structure the vanilla `/place structure` command can put there: 2 villages (two variants), pillager
outpost, desert temple, jungle temple, witch hut, igloo, woodland mansion, trail ruins, ruined portal, shipwreck, ocean monument, ocean ruins,
buried treasure, mineshaft (plus a badlands one), stronghold, trial chambers and ancient city. Ones that need water (monument, ruins, shipwreck,
buried treasure) are skipped when the area has none; the rest sit in a matching biome cell when there is one, else on any land. The card book lists
all of them (10 per page, click the map to flip pages). Squares that need a structure: about 4 per card (500 areas, 0 unobtainable cards).

New structure squares: Dark Oak Log (outpost, mansion or dark forest), Blue Terracotta (desert temple), White Carpet (igloo or sheep), Oak Fence
(mineshaft), Mossy Cobblestone Stairs (jungle temple), Prismarine Bricks and Dark Prismarine (ocean monument), Copper Bulb and its waxed or
weathered variants (trial chambers), Red Carpet (mansion), Mud Bricks (trail ruins), Totem of Undying (mansion, evoker), Soul Lantern (ancient
city), Heart of the Sea (buried treasure, listed with its chest column). Mossy Stone Bricks also come from the stronghold.
Shipwreck, ocean ruins and the ruined portal variants have no square of their own (the portal already has Netherrack and Nether Brick).


## Easy (76 items)

| Item | Needs | Notes |
|---|---|---|
| Smooth Stone | anywhere |  |
| Cracked Stone Bricks | anywhere |  |
| Polished Granite | anywhere |  |
| Polished Diorite | anywhere |  |
| Polished Andesite | anywhere |  |
| Flint | anywhere |  |
| Fletching Table | anywhere |  |
| Grindstone | anywhere |  |
| Charcoal | anywhere |  |
| Torch | anywhere |  |
| Campfire | anywhere |  |
| Furnace | anywhere |  |
| Smoker | anywhere |  |
| Coarse Dirt | anywhere |  |
| Cobblestone Wall | anywhere |  |
| Armor Stand | anywhere |  |
| Chiseled Bookshelf | anywhere | wood only |
| Composter | anywhere | wood only |
| Ladder | anywhere | wood only |
| Barrel | anywhere | wood only |
| Oak Sapling | Oak trees | near: easy, else +1 tier |
| Birch Sapling | Birch trees | near: easy, else +1 tier |
| Spruce Sapling | Spruce trees (taiga) | near: easy, else +1 tier |
| Dark Oak Sapling | Dark Forest | near: easy, else +1 tier |
| Acacia Sapling | Savanna | near: easy, else +1 tier |
| Jungle Sapling | Jungle | near: easy, else +1 tier |
| Cherry Sapling | Cherry Grove | near: easy, else +1 tier |
| Mangrove Propagule | Mangrove Swamp | near: easy, else +1 tier |
| Pink Petals | Cherry Grove | near: easy, else +1 tier |
| Sweet Berries | Taiga | near: easy, else +1 tier |
| Cocoa Beans | Jungle | near: easy, else +1 tier |
| Brown Dye | Jungle | near: easy, else +1 tier |
| Melon Slice | Jungle | near: easy, else +1 tier |
| Bamboo | Jungle / Bamboo Jungle | near: easy, else +1 tier |
| Cactus | Desert or badlands | near: easy, else +1 tier |
| Green Dye | Desert or badlands | near: easy, else +1 tier |
| Red Sand | Badlands | near: easy, else +1 tier |
| Orange Terracotta | Badlands | near: easy, else +1 tier |
| Yellow Terracotta | Badlands | near: easy, else +1 tier |
| Red Sandstone | Badlands | near: easy, else +1 tier |
| Snowball | Snowy biome | near: easy, else +1 tier |
| Snow Block | Snowy biome | near: easy, else +1 tier |
| Snow (layer) | Snowy biome | near: easy, else +1 tier |
| Blue Orchid | Swamp | near: easy, else +1 tier |
| Lily Pad | Swamp | near: easy, else +1 tier |
| Mangrove Roots | Mangrove Swamp | near: easy, else +1 tier |
| Azure Bluet | Plains, meadow or flower forest | near: easy, else +1 tier |
| Oxeye Daisy | Plains, meadow or flower forest | near: easy, else +1 tier |
| Cornflower | Plains, meadow or flower forest | near: easy, else +1 tier |
| Allium | Flower forest or meadow | near: easy, else +1 tier |
| Lily of the Valley | Flower Forest | near: easy, else +1 tier |
| Orange Tulip | Flower Forest | near: easy, else +1 tier |
| Pink Tulip | Flower Forest | near: easy, else +1 tier |
| Lilac | Forest or flower forest | near: easy, else +1 tier |
| Peony | Forest or flower forest | near: easy, else +1 tier |
| Rose Bush | Forest or flower forest | near: easy, else +1 tier |
| Sunflower | Sunflower Plains | near: easy, else +1 tier |
| Feather | Cows, sheep, pigs, chickens | near: easy, else +1 tier |
| Leather | Cows, sheep, pigs, chickens | near: easy, else +1 tier |
| Item Frame | Cows, sheep, pigs, chickens | near: easy, else +1 tier |
| Orange Dye | Cows, sheep, pigs, chickens | near: easy, else +1 tier |
| Painting | Cows, sheep, pigs, chickens or meadow | near: easy, else +1 tier |
| Glass | Sand (desert, beach, river) or Badlands | near: easy, else +1 tier |
| Smooth Sandstone | Sand (desert, beach, river) | near: easy, else +1 tier |
| Muddy Mangrove Roots | Mangrove Swamp | near: easy, else +1 tier |
| Birch Boat | Birch trees | near: easy, else +1 tier, wood only |
| Spruce Trapdoor | Spruce trees (taiga) | near: easy, else +1 tier, wood only |
| Dark Oak Fence | Dark Forest | near: easy, else +1 tier, wood only |
| Acacia Fence Gate | Savanna | near: easy, else +1 tier, wood only |
| Jungle Door | Jungle | near: easy, else +1 tier, wood only |
| Cherry Chest Boat | Cherry Grove | near: easy, else +1 tier, wood only |
| Mangrove Trapdoor | Mangrove Swamp | near: easy, else +1 tier, wood only |
| Bamboo Mosaic | Jungle / Bamboo Jungle | near: easy, else +1 tier, wood only |
| Bamboo Raft | Jungle / Bamboo Jungle | near: easy, else +1 tier, wood only |
| Stripped Cherry Log | Cherry Grove | near: easy, else +1 tier, wood only |
| Stripped Acacia Log | Savanna | near: easy, else +1 tier, wood only |

## Medium (81 items)

| Item | Needs | Notes |
|---|---|---|
| Arrow | anywhere | cave |
| Bone | anywhere | cave |
| String | anywhere | cave |
| Spider Eye | anywhere | cave |
| Rotten Flesh | anywhere | cave |
| Gunpowder | anywhere | cave |
| Bow | anywhere | cave |
| Fishing Rod | anywhere | cave |
| Loom | anywhere | cave |
| Lantern | anywhere | cave |
| Chain | anywhere | cave |
| Stonecutter | anywhere | cave |
| Cauldron | anywhere | cave |
| Rail | anywhere | cave |
| Shears | anywhere | cave |
| Iron Trapdoor | anywhere | cave |
| Smithing Table | anywhere | cave |
| Tripwire Hook | anywhere | cave |
| Hopper | anywhere | cave |
| Trapped Chest | anywhere | cave |
| Flint And Steel | anywhere | cave |
| Shield | anywhere | cave |
| Bucket | anywhere | cave |
| Water Bucket | Ocean or River or swamp/beach water | cave |
| Milk Bucket | Cows, sheep, pigs, chickens or mooshrooms | near: easy, else +1 tier, cave |
| Chest Minecart | anywhere | cave |
| Furnace Minecart | anywhere | cave |
| Blast Furnace | anywhere | cave |
| Copper Ingot | anywhere | cave |
| Lightning Rod | anywhere | cave |
| Raw Copper Block | anywhere | cave |
| Cobbled Deepslate | anywhere | deep ore |
| Deepslate (smelted) | anywhere | deep ore |
| Tuff | anywhere | deep ore |
| Note Block | anywhere | deep ore |
| Dropper | anywhere | deep ore |
| Lapis Lazuli | anywhere | deep ore |
| Glow Lichen | anywhere |  |
| Dead Bush | Desert or badlands | near: easy, else +1 tier |
| Fern | Taiga or jungle | near: easy, else +1 tier |
| Vine | Jungle or swamp | near: easy, else +1 tier |
| Seagrass | Ocean or River or swamp/beach water | near: easy, else +1 tier |
| Brown Mushroom | anywhere |  |
| Red Mushroom | anywhere |  |
| Mushroom Stew | anywhere |  |
| Sugar Cane | Ocean or River or swamp/beach water | near: easy, else +1 tier |
| Cartography Table | Ocean or River or swamp/beach water | near: easy, else +1 tier |
| Dried Kelp | Ocean (kelp) | near: easy, else +1 tier |
| Ink Sac | Ocean or River | near: easy, else +1 tier |
| Black Dye | Ocean or River | near: easy, else +1 tier |
| Cooked Cod | Ocean or River or swamp/beach water | near: easy, else +1 tier |
| Cooked Salmon | Ocean or River or swamp/beach water | near: easy, else +1 tier |
| Brick | Ocean or River or swamp/beach water or lush caves | near: easy, else +1 tier |
| Terracotta | Ocean or River or swamp/beach water or lush caves or Badlands | near: easy, else +1 tier |
| Melon (block) | Jungle | near: easy, else +1 tier |
| Scaffolding | Jungle / Bamboo Jungle | near: easy, else +1 tier, cave |
| Chiseled Sandstone | Desert | near: easy, else +1 tier |
| Chiseled Red Sandstone | Badlands | near: easy, else +1 tier |
| Cherry Hanging Sign | Cherry Grove | near: easy, else +1 tier, cave |
| Acacia Hanging Sign | Savanna | near: easy, else +1 tier, cave |
| Cooked Rabbit | Rabbits (desert, snow, taiga, meadow, cherry) | near: easy, else +1 tier |
| Rabbit Hide | Rabbits (desert, snow, taiga, meadow, cherry) | near: easy, else +1 tier |
| Red Bed | Cows, sheep, pigs, chickens or meadow | near: easy, else +1 tier |
| Light Gray Wool | Cows, sheep, pigs, chickens or meadow | near: easy, else +1 tier |
| Light Blue Dye | Swamp | near: easy, else +1 tier |
| Carrot | Village | village |
| Baked Potato | Village | village |
| Beetroot | Village | village |
| Bread | Village | village |
| Bell | Village | village |
| Dark Oak Log | Pillager Outpost or Dark Forest or Woodland Mansion |  |
| Blue Terracotta | Desert Temple |  |
| White Carpet | Igloo or Cows, sheep, pigs, chickens or meadow |  |
| Oak Fence | Mineshaft | wood only |
| Netherrack | Ruined Portal |  |
| Nether Brick (item) | Ruined Portal |  |
| Moss Block | Lush Caves | near: easy, else +1 tier |
| Flowering Azalea | Lush Caves | near: easy, else +1 tier |
| Big Dripleaf | Lush Caves | near: easy, else +1 tier |
| Rooted Dirt | Lush Caves | near: easy, else +1 tier |
| Glow Berries | Lush Caves | near: easy, else +1 tier |

## Hard (54 items)

| Item | Needs | Notes |
|---|---|---|
| Gold Ingot | anywhere | deep ore |
| Golden Shovel | anywhere | deep ore |
| Golden Sword | anywhere | deep ore |
| Golden Carrot | Village | deep ore, village |
| Glistering Melon Slice | Jungle | deep ore |
| Clock | anywhere | deep ore |
| Compass | anywhere | deep ore |
| Repeater | anywhere | deep ore |
| Piston | anywhere | deep ore |
| Redstone Block | anywhere | deep ore |
| Detector Rail | anywhere |  |
| Activator Rail | anywhere |  |
| Dispenser | anywhere | deep ore |
| Crafter | anywhere | deep ore |
| Diamond | anywhere | diamonds |
| Jukebox | anywhere | diamonds |
| Diamond Shovel | anywhere | diamonds |
| Lapis Block | anywhere | deep ore |
| Lava Bucket | anywhere | cave |
| Hopper Minecart | anywhere | cave |
| Iron Block | anywhere | cave |
| Copper Block | anywhere | cave |
| Cut Copper | anywhere | cave |
| Brush | Cows, sheep, pigs, chickens | cave |
| Book | Cows, sheep, pigs, chickens |  |
| Beetroot Soup | Village | village |
| Carrot on a Stick | Village | cave, village |
| Hay Block | Village | village |
| Cobweb | Mineshaft | cave |
| Mossy Cobblestone Stairs | Jungle Temple |  |
| Prismarine Bricks | Ocean Monument |  |
| Dark Prismarine | Ocean Monument |  |
| Copper Bulb | Trial Chambers |  |
| Red Carpet | Woodland Mansion |  |
| Mud Bricks | Trail Ruins |  |
| Powder Snow Bucket | Grove (powder snow) | cave |
| Tropical Fish Bucket | Warm ocean or mangrove | cave |
| Pufferfish Bucket | Warm ocean | cave |
| Cod Bucket | Ocean (cod) | cave |
| Salmon Bucket | River or cold ocean | cave |
| Sea Pickle | Warm Ocean |  |
| Tnt | Sand (desert, beach, river) or Desert Temple | cave |
| Bone Block | anywhere | cave |
| Crossbow | anywhere | cave |
| Pointed Dripstone | Dripstone Caves |  |
| Dripstone Block | Dripstone Caves |  |
| Cracked Deepslate Bricks | anywhere | deep ore |
| Tuff Bricks | anywhere | deep ore |
| Mossy Cobblestone | Jungle or swamp or Lush Caves |  |
| Mossy Stone Bricks | Jungle or swamp or Lush Caves or Stronghold |  |
| Flower Pot | Ocean or River or swamp/beach water or lush caves |  |
| Decorated Pot | Ocean or River or swamp/beach water or lush caves |  |
| Spore Blossom | Lush Caves |  |
| Hanging Roots | Lush Caves |  |

## Very hard (11 items)

| Item | Needs | Notes |
|---|---|---|
| Diamond Pickaxe | anywhere | diamonds |
| Diamond Sword | anywhere | diamonds |
| Diamond Hoe | anywhere | diamonds |
| Obsidian | anywhere | diamonds |
| Gold Block | anywhere | deep ore |
| Golden Helmet | anywhere | deep ore |
| Powered Rail | anywhere | deep ore |
| Anvil | anywhere | cave |
| Totem of Undying | Woodland Mansion |  |
| Soul Lantern | Ancient City |  |
| Heart of the Sea | Buried Treasure |  |

