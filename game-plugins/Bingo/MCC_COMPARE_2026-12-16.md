# Bingo but Fast: our version against MCC's (read-only audit, 2026-12-16)

Scope: the kit, the objective types and the card spread. Out of scope, as the owner asked: structure-locating hints, teleporting and card layout. No code was changed.

## Sources
- **W1** MCC wiki, Bingo but Fast (wikitext, read 2026-12-16): https://mcchampionship.wiki.gg/wiki/Bingo_but_Fast . It covers the Goal section, the History table, the Appearances table and the lateral-thinking challenge trivia.
- **W2** MCC wiki, Bingo Card: https://mcchampionship.wiki.gg/wiki/Bingo_Card . It covers the card contents from MCC 34 on and the themed-card trivia.
- **W3** The 14 card images published since the MCC 34 overhaul, `File:BingoCard-MCC{34,Party,35,4KO,P24,HH,ME,BG,MU,DD,HT,P26,HS,FS}.jpg`, plus P23 as a pre-overhaul example, all on mcchampionship.wiki.gg. Every square was read off the image: its objective, whether it is an item or a challenge, and how many of the 10 teams completed it. Those completion counts are the only difficulty data MCC publishes.
- **Repo:** `game-plugins/research/mcc_archive/.../wiki__Games_Updates_Season_4_.txt` and `game-plugins/research/dome/mechanics_vote/sources/updates_s4.txt` add one note: "more rockets were provided" for Nether Bingo at HH. `game-plugins/research/bingo_design.md` covers community plugins only and has no MCC card data. The wiki does not have item-list or objective-list subpages; the per-event card images are the only lists.

---

## 1. MCC's kit

| Period | Kit | Source |
|---|---|---|
| MCC 7 to MCC 13 (incl. JJ, SC); 8-minute game | The wiki does not document the tool kit. It records only the **Teleportation Pearl**, added in MCC 8 (it teleports you to a teammate or back to spawn). The wiki also notes "Crafted items will now disappear on craft" (MCC 8). | W1 History |
| **MCC AF (April Fools 2023) onward** | **Netherite tools and an Elytra** at the start. The game went from 8 to 10 minutes. | W1 History "MCC AF" |
| **MCC P23 onward** | Plus **2 firework rockets** at the start. | W1 History "MCC P23" |
| **MCC 34 onward (the current game)** | Plus **more rockets given during the game**, and players can move on the spawn platform before the start. | W1 History "MCC 34" |
| Current standard, as the Goal section states it | "a set of **enchanted netherite tools, elytra, firework rockets**, and advantageous status effects (**speed and saturation**)", plus the Teleportation Pearl and the bingo card. | W1 Goal |
| HH (Nether Bingo) | The same kit, with "more rockets". | Season 4 updates (repo copy) |

**Is the elytra standard? Yes.** Every Bingo but Fast since MCC AF has had it, on every map:
- Mountain Bingo (AF), Pride Valley (P23), Deep Woods (34), Swamps (PARTY), Permafrost (35), Coral Bay (4KO), Clearleaf Forest (P24), Nether Bingo (HH), Der Wald (ME), Pale Garden (BG), Old Dome (MU), Cherry Ring (DD), Boatem (HT), Golden Canyons (P26), Dividido (HS), Dappled Forest (FS).
- That is 16 of the 16 events played since AF. R2 (Deep Woods) was skipped.
- The cards confirm it: FS has the challenge "Fall 300 blocks **without elytra**", and several cards ask for a block placed at y 250 or y 300.

**Tools:**
- Netherite, enchanted. The wiki does not name the enchantments or the exact tool set.
- There is no food: Saturation replaces it.
- Speed is given. The wiki does not give its level.

## 2. MCC's objective types and card spread

From MCC 34 on, a square is **either an item, or a challenge** (W1 Goal, W2). Items are tracked by the item (sometimes with a count: "3x", "20x", "64x"). Challenges are custom tasks. **There is no "advancement" type**: none of the 142 challenges on the 14 cards is phrased as a vanilla advancement. Before MCC 34 (P23 and earlier) every square was an item.

### 2a. Challenge types (all 142 challenges on the 14 cards since MCC 34, classified by me)

| Type | Count (per card) | Examples, with event |
|---|---|---|
| Use or interact with a block, incl. break N, fill, light, consume, craft | 48 (3.4) | Smash 10 Glass Panes (34); Tune a Note Block (34); Fill a Composter (35, 4KO, DD); Shoot a Target block with an Arrow (35, 4KO, MU, DD, HS); Light a Nether Portal (HH, HS, FS); Hoe 100 blocks (PARTY, ME); Strip... 20 logs (DD); Break 32 Ice blocks (HS); Give an armor stand all armor pieces (P24, ME, MU); Write a book (P24); Drink Milk (4KO); Stay hydrated (P26); Craft a Stone Wall (P26); Walk through 5 different doors (FS) |
| Reach a place, height or depth (incl. map landmarks) | 21 (1.5) | Touch Bedrock (34, HH, MU); Place a block above y 250 / at y 300 (34, PARTY, BG, HS); Place a block below y=0 (HT); Get to space! (4KO); Visit all four corners as a team (4KO); Hang a sign above y=200 (P26); Find an abandoned camp (FS); Fall 300 blocks without elytra (FS); Stand atop the spire (HT, map landmark) |
| Social, team or PvP | 19 (1.4) | Sit in a boat together with a teammate (34); Squash another player with an Anvil (34); Hook another player with a Fishing Rod (34, 4KO, FS); Share a flower with another player (34, P24, P26); Get all teammates in Minecarts (BG, DD); Give another player Coal (35); Spell PRIDE as a team (P26) |
| Mob interaction, not a kill | 13 (0.9) | Tame a Horse (PARTY, ME); Fish a chicken with a rod (P24, ME); Catch an Axolotl (BG); Catch a tropical fish (P26); Trade with a Villager (HS); Manually ignite a creeper (FS); Milk... a cow (DD) |
| Kill a mob | 10 (0.7) | Slay 5 Hostile Mobs (34); Kill a Snow Golem (34, HS); Kill an Iron Golem (35, MU, HS); Defeat 4 Chickens (PARTY); Kill a Creaking (BG); Kill a copper golem (FS); Punch a Frog / a bat (PARTY, BG) |
| Receive an effect or damage | 10 (0.7) | Receive Darkness from a Warden (34); Freeze in Powdered Snow (35); Get Dolphin's Grace (4KO); Mining Fatigue, you must get (4KO); Get poisoned (P26); Get a status effect (FS); Get squashed by an anvil / blown up by TNT (HT); Get killed by a falling dripstone (DD) |
| Chat, meta or riddle | 10 (0.7) | Count from 1 to 3 in chat without being interrupted (PARTY); !eman ruoy yaS (PARTY); Leave with leaves (PARTY); Vote! / Vote in the dome! (PARTY, MU); Accept the terms and conditions (MU); Moo at a cow (P26, HS); Red, coarse and irritating, which means get red sand (4KO) |
| Travel in a vehicle | 6 (0.4) | Travel 15 blocks in a Minecart (PARTY, MU, P26); Travel 100 blocks in a boat (35, HS); Be sucked underwater in a boat (4KO) |
| Collect a set | 5 (0.4) | Have 6 different types of flower in your hotbar (PARTY, MU); Collect every colour of wool (MU); Collect 5 different leaf blocks (FS); Wear a full set of golden armor (4KO) |

### 2b. Item squares (208 items on the same 14 cards)
- **About 82 % are crafted or processed items.** Examples: Campfire, 4x Flower Pot, Mushroom Stew, Terracotta, Lantern, Piston, Redstone Repeater, Jukebox, Block of Lapis, Glazed Terracotta, Concrete or Concrete Powder, Chiseled Bookshelf, Crafter, Decorated Pot, Tuff Bricks, Golden Apple, Crossbow, Enchanting Table.
- **About 12 % are raw gathered blocks or plants.** Examples: Grass, Tuff, Glow Lichen, Sweet Berries, Obsidian, Amethyst Shard, Rose Bush, Azalea, Sea Pickle.
- **About 5 % are cooked or mob items.** Examples: Cooked Porkchop, Cooked Salmon, Milk Bucket, Glow Ink Sac.
- **Under 2 % are structure loot.** Examples: Sponge and Prismarine at the ocean map 4KO.
- **Quantity squares: 25 in 14 cards (about 1.8 per card).** Examples: 3x Glass Bottle, 3x Dried Kelp, 20x Snow Block, 5x Glow Lichen, 20x Bone Block, 16x Brown Concrete, 64x Paper, 10x Slime Block, 10x Honey Block, 32x Poplar Shelf.
- Cards are often themed: a rainbow row (P24), five hoes in a column (HH), five brick types on a diagonal (BG), partner challenges (DD), new items from the Fall 2026 drop (FS) (W2 Trivia).

### 2c. The spread on a typical MCC card
MCC shows **no difficulty tiers**: every square pays the same (50/40/30/20/10/5 by completion order, W1 Coin Rewards). For difficulty, I bucketed each square by how many of the 10 teams completed it.

| Card | Items | Challenges | Easy (9-10 teams) | Medium (6-8) | Hard (3-5) | Very hard (0-2) |
|---|---|---|---|---|---|---|
| 34 | 14 | 11 | 14 | 8 | 3 | 0 |
| PARTY | 12 | 13 | 9 | 7 | 5 | 4 |
| 35 | 16 | 9 | 13 | 4 | 3 | 5 |
| 4KO | 13 | 12 | 11 | 7 | 6 | 1 |
| P24 | 15 | 10 | 17 | 3 | 4 | 1 |
| HH (Nether) | 19 | 6 | 18 | 4 | 2 | 1 |
| ME | 21 | 4 | 7 | 9 | 7 | 2 |
| BG | 19 | 6 | 10 | 9 | 4 | 2 |
| MU | 12 | 13 | 9 | 10 | 4 | 2 |
| DD | 13 | 12 | 18 | 3 | 2 | 2 |
| HT | 13 | 12 | 8 | 7 | 4 | 6 |
| P26 | 13 | 12 | 12 | 9 | 3 | 1 |
| HS | 15 | 10 | 13 | 5 | 5 | 2 |
| FS | 13 | 12 | 13 | 8 | 3 | 1 |
| **Average** | **14.9** | **10.1** (median 11.5, range 4-13) | **12.3** | **6.6** | **3.9** | **2.1** |

Items and challenges are about equally hard: on average 7.5 of 10 teams completed an item square and 7.2 of 10 a challenge square. Challenges are spread across the whole range, not only at the easy end.

Caveat: these counts come from 40 top players with elytra, rockets, netherite tools and Saturation, on hand-made themed maps. They measure what MCC players managed, not what MCC designed for.

---

## 3. Our version

### Kit
`BingoGame.java:774-781` (`giveKit`), `:765-772` (`tool`), `:759-763` (`applySpeed`):
- unbreakable **iron** pickaxe, axe and shovel, each with Efficiency II;
- 64 cooked beef (`config.yml:48`);
- permanent Speed I;
- the Cave Finder and the Bingo Card.

There is **no elytra, no fireworks and no Saturation**.

### Objective types
There is only one: **have the item in your inventory, count 1.**
- `BingoGame.java:858-882` collects the Materials held (inventory and cursor) every 0.5 s, and `BingoItem.matches` (`BingoItem.java:96-99`) tests set membership.
- There is no quantity, no challenge, no event-based objective and no advancement.

### Pool
The pool is in `BingoItem.java:236-482`. The code has 222 items, by listed tier: 77 easy, 90 medium, 45 hard, 10 very hard. (`BINGO_ITEM_POOL.md:4` says 76/81/54/11; that list is out of date.)

I classified the pool by source:

| Source | Items |
|---|---|
| Biome-specific (saplings, flowers, sand, snow, lush-cave plants...) | 79 |
| Cave or ore chain (iron, copper, gold, redstone, diamond, lapis, deepslate) | 61 |
| Mob or animal drop | 33 |
| Structure | 25 |
| Generic stone, flint or wood crafts | 20 |
| Wood-only crafts | 4 |

### Spread
- **The tier mix is fixed at 13 easy, 7 medium, 4 hard and 1 very hard.**
  - Set in `config.yml:10` and `Settings.java:9`, and applied in `BingoGame.java:387` through `BingoItem.generateCard` (`BingoItem.java:496-525`).
  - The generator is random only inside each tier.
  - Picks are weighted, with biome-, structure- and mob-specific items counting double (`BingoItem.java:562`). At most one item per group, and at most 2 wood-only items (`config.yml:13`).
  - "dyn" biome items are easy only when their biome is within about 220 blocks of the start, and one tier harder otherwise (`BingoItem.java:69-73`).
- **Composition by source.** I simulated 3000 cards with the same rules, every requirement met, and every dyn biome near the start. The script is in the session scratchpad and is not committed.

| | Biome-specific | Mob or animal | Cave or ore | Structure | Generic | Wood craft |
|---|---|---|---|---|---|---|
| Whole card | **12.4** | 3.6 | 3.6 | 3.0 | 2.1 | 0.3 |
| Of the 13 easy squares | **9.5** | 1.4 | 0 | 0.3 | 1.5 | 0.3 |

When few biomes are near, the easy squares shift to generic stone and wood crafts, and biome items move up to medium. A real area is somewhere between the two cases.

So **about half of our card is "go and pick up a biome thing"** (a sapling, a flower, red sand, a snowball), and about 3 squares need a placed structure.

### Scoring
Every square pays the same coins, `[68,68,68,68]` (`config.yml:21`). MCC also pays every square the same.

`README.md:84` still describes the old tier points (3/5/8/12). That is a documentation drift only.

---

## 4. Differences

| Topic | MCC (since MCC 34; kit since AF) | Ours |
|---|---|---|
| Elytra | **Yes**, at every event since AF (16 of 16) | No |
| Fireworks | 2 at the start, more during the game (more again on the Nether map) | None |
| Tools | Enchanted **netherite** | Unbreakable iron, Efficiency II |
| Food | None needed (**Saturation**) | 64 steak, hunger on |
| Speed | Yes (level not stated) | Speed I |
| Square types | Items **and challenges** | Items only |
| Challenges per card | 10.1 on average (4-13) | 0 |
| Quantity squares | about 1.8 per card | 0 (always count 1) |
| Items: crafted or processed | about 82 % of item squares | a minority: on a biome-rich card, about 12 of 25 squares are raw biome pickups |
| Raw biome pickups | about 12 % of item squares (about 2 per card) | **about 9.5 of the 13 easy squares** (near case) |
| Structure-only squares | about 0 (map-landmark challenges instead) | about 3 per card |
| Difficulty spread | measured 12.3 / 6.6 / 3.9 / 2.1 (easy / med / hard / v.hard) | designed 13 / 7 / 4 / 1 |
| Advancement squares | none | none |
| Themed rows or cards | frequent | none |
| Map | hand-made themed map per event | random seed, 13 small biomes |

**About the "weird spread":** our difficulty spread is almost the same as MCC's measured spread (13/7/4/1 against 12.3/6.6/3.9/2.1). What differs is the **content**:
- Half of our card is raw biome pickups. MCC's items are crafted things.
- We have no challenges, where MCC has about 10.
- We have no quantities, where MCC has about 2.
- We have about 3 structure squares, where MCC has none.

That content difference is most likely what feels off.

## 5. Recommended changes, ranked (not implemented)

1. **Adopt MCC's kit**: elytra, 2 fireworks at the start plus periodic refills, enchanted netherite tools, and Saturation instead of the steak; keep Speed.
   - It is MCC standard at every event since AF.
   - It changes travel completely, so the tiers in `BINGO_ITEM_POOL.md`, which assume Speed I and iron, must be re-estimated.
   - The 1200-block border may feel small with elytra.
2. **Add challenge squares, about 10 per card (range 6-12).** This needs a new objective type in `BingoItem` and event listeners.
   - Start with the types that work in a random world: reach a height or depth (place a block above y 250, touch bedrock, below y 0); kill or interact with a mob (snow or iron golem, tame a horse, fish a chicken, trade with a villager); use or interact with a block (fill a composter or cauldron, shoot a target, tune a note block, light a portal frame, break N blocks); get an effect (powder-snow freeze, poison, Dolphin's Grace); a vehicle trip (15 blocks by minecart, 100 by boat); social (share a flower, hook a player, all teammates in boats); collect a set (6 flowers in the hotbar).
   - Leave out map-landmark challenges, because we have no hand-made map, and chat or meta jokes, which are for special events only.
3. **Rebalance the item pool towards crafted or processed items, and cut raw biome pickups to about 2-3 per card.**
   - Today the easy tier is mostly saplings and flowers.
   - MCC-style easy items: Campfire, Flower Pot, Mushroom Stew, Terracotta, Glass Bottle, Chiseled Stone Bricks, Coarse Dirt, Dried Kelp, Smoker, Grindstone.
   - MCC-style medium or hard items: Concrete or Powder, Glazed Terracotta, Lantern, Piston, Repeater, Jukebox, Lapis Block, Crafter, Chiseled Bookshelf, Tuff Bricks, Golden Apple, Crossbow, Enchanting Table.
   - One way to do it: a per-card cap on items with a biome `need`.
4. **Add quantity squares, about 2 per card** (3x, 4x, 5x, 10x-20x, 64x of cheap items).
   - `matches` would need to count amounts, not test membership.
5. **Cut structure-only squares from about 3 to 0-1 per card.** MCC has none; it uses landmark or structure challenges such as "Find an abandoned camp" instead.
   - The structure hints stay as they are (out of scope); only the number of squares that need a structure changes.
6. **Keep the difficulty spread, retuned after item 1.** Ours already matches MCC (12-13 / 7 / 4 / 1-2). Moving to 12/7/4/2 would mirror MCC more exactly.
7. **Optional: themed cards or rows** (a colour row, a "five hoes" column), as MCC does at special events.
8. **Documentation drift, no gameplay effect:**
   - `README.md:46` says Heart of the Sea was removed, but it is in the pool (`BingoItem.java:481`).
   - `README.md:84` still lists tier points, but the coins are flat (`config.yml:21`).
   - `BINGO_ITEM_POOL.md:4` gives old tier counts.
