# Sky Battle - owner feedback 1 (review page v1, 2026-11-25)

> ## :white_check_mark: PERMISSION - every MCC Sky Battle map by Noxcrew
>
> **Noxcrew (the Minecraft Championship) publicly allows recreations of EVERY Sky Battle map they built.**
> This is not limited to one map: it covers **all** MCC Sky Battle maps Noxcrew designed, including
> **Blizzard, Candy Land, Classic, Coral, Forest Hill, Medieval, Mesa Madness, Mesa-tanic, Mesnow, Metro,
> Sandyland and Supercompressor.**
>
> This project is exactly such an existing recreation, built from the reference material in this research pack and
> shipped as `game-plugins/SkyBattleMcc` (tonight's mccskybattle) and `game-plugins/SkyBattle`.
>
> **What that means for this folder:**
> - These files, images, frames and notes may be used to rebuild any of Noxcrew's MCC Sky Battle maps.
> - Recreating them is permitted; just **credit Noxcrew / Minecraft Championship** wherever the map is shown,
>   named or shipped, and keep this permission notice with the files.
> - The reference images and frames themselves stay third-party MCC material (broadcasts and the MCC wiki).
>
> *Permission note for the Block Showdown project, by the owner of this repository.*

Status key: [x] done, [ ] to do (island-by-island redesign order: ore crag -> mid -> dungeons -> treasures -> rest).

## Layout
- [x] Resource (cave) islands more common; filler fine as is.
- [x] Sacrifice islands: exactly one per team (no extras from the random fill).
- [ ] A few visual variations for every resource island.
- [ ] Treasure islands: 2-3 variations each, more inspired designs, less "upside-down mountain with a flat top".
- [ ] Filler islands could be more interesting (idea of having them is good).
- [ ] All islands more complex geometrically.

## Islands
- Ore Crag: idea is great. [x] ladder in/out of the top, [x] larger, [x] wood platforms at the top and sides so it reads as a mineshaft, not a grey cube.
- [ ] Mid: take inspiration from the MCC centre castle, but bigger; test walkability so it's fun; underground section like MCC if possible. Show a sample preview before finishing.
- [ ] Dungeons: 5 types (bone pit, jungle temple, nether fortress, ice caves, trial chamber), 3 visual variations each, used interchangeably; jungle temple partly open to the air. Keep the current bone pit look.
- [x] Bone pit = easy early-game dungeon: a few skeletons, one chest, poor loot (worn bow, a handful of arrows, bone meal...).
- [x] Dungeon loot too strong: no golden apples or ender pearls (reserved for mid); guaranteed low-tier food (apples, carrots, baked potatoes), chance of high-tier food (cooked beef/mutton/chicken) and extra food; bow guaranteed with fewer arrows; iron sword at low chance; iron armour = 20% for one random piece, then 20% for another.
- Clay Mesa: looks good, drops good. [x] add cobwebs.
- Sunken Shrine: [ ] theme around sea temples, shape not the upside-down mountain; [x] trident stays; [x] chance of raw/cooked fish.
- Ember Rock: looks good. [x] chance of flint and steel, 1-3 obsidian, some netherrack. [ ] disable the nether (block portals) in the runtime.
- Dune Spire: [x] Power bow + 24 arrows too strong over the void -> replaced with the brush + suspicious sand dig site (owner: "really good"). [ ] design.
- Frost Cap: [ ] visual overhaul: ring of packed/blue ice spikes, 1-block-thin ice disc with the chest in the centre. [x] more snowballs.
- Mycel Knoll: [ ] more interesting visually; [x] no stew: 1-3 mooshrooms spawn + a few bowls; [x] golden apples 1-3.
- Moss Hollow: [ ] more interesting visually; [x] spectral arrows; shield -> something more thematic; splash healing stays.
- [ ] New island: Witch Hut on a swamp with a witch inside that gives an assortment of buffs.
- [ ] Invisibility in this mode: fully invisible except boots (players keep all armour points).
- Amethyst Geode: [ ] larger; [x] no wind charges -> rare minerals: some iron, gold, maybe 1-2 diamonds, coal, cobble.
- Soul Altar: [ ] more aggressive visuals, not the upside-down mountain; Binding of Isaac sacrifice-room style but blue.
- Scholar's Grove: [ ] library theme; [ ] lapis easier to find (players won't dig for it); [x] feather falling -> unbreaking.
- Wizard Tower: [ ] "lowkey really ugly" -> redesign; spells are nice. [x] spells also in dungeons/treasure islands, rarely, where it fits.

## Reply 1 (2026-11-25)
- [x] Bow only in the Bone Pit (thematic); Bone Pit spawns 5 skeletons.
- [x] Each other dungeon type gets its own themed loot and mobs: jungle (bogged + cave spiders; arrows, lingering poison, vines -> craft tipped arrows), nether fortress (wither skeletons + blaze; blaze rods, fire charges, gold), ice caves (strays; snowballs, blue ice, powder snow), trial chamber (breeze; wind charges, breeze rod).
- [x] No copper anywhere (useless without copper gear on 1.21.1): cave copper ore -> coal ore, trial chamber copper blocks -> iron nuggets.
- [x] Diamonds: each cave island has 3-6 diamond ores (random per cave), sealed deep. Owner: fine because teams of 4 must mine a long time; buff mid loot to match when we do mid.
- [x] Caves: far more coal and iron, in veins instead of single scattered ores (a team of 4 lives off 1-3 caves a round). Ore Crag ~40 coal / ~23 iron, Dripstone Hollow ~28 coal / ~18 iron.
- [x] Caves per map: between 1x and 2x the number of teams (teams of 4). More ore: Ore Crag ~65 coal / ~44 iron, Dripstone Hollow ~45 coal / ~33 iron; every coal/iron vein touches air (no hidden veins); every diamond ore is buried behind exactly one block.
- [x] Map radius doubled: spawn ring 110 -> 220 blocks from mid, outer edge 136 -> 272 (same island density, ~337 islands). [ ] Decide how many loot islands the bigger map should hold (fill now gives ~55 treasure, ~25 dungeons, ~25 wizard towers).
- [x] Every loot chest (not sacrifice) gets themed building blocks: one soft + one hard stack, 16-32 each (e.g. snow/packed ice, netherrack/blackstone, sandstone/bone block). Clay Mesa keeps its 3 terracotta stacks; dig-site finds have none (the Dune Spire chest does).
- [x] Far fewer filler islands (~80 per map instead of ~205 (owner: 40 too few, +40); gaps may exceed the old 10-12 spacing). New filler variants: snow drift, ice shard, prismarine chunk, oasis.

## Reply 2 (2026-11-29)
- [x] Food doubled on every island (spawn steak 8 -> 16, mid 8-12 per pick, dungeon food, fish, glow berries...). Golden apples not counted as food.
- [x] Treasure islands: other stackable items x1.5 (cobwebs, fish already doubled, pearls 3 -> 5, snowballs 2x24, bowls, spectral arrows, geode minerals, obsidian, dig-site finds...). Building-block pairs, weapons/tools and golden apples unchanged.
- [x] 50% chance of a second copy of the rare weapons (Loyalty trident, Fire Aspect sword).
- [x] Clay Mesa: terracotta halved and chance-based, 16-48 of each colour (average 32).
- [ ] Next: improve every island build for gameplay fantasy before game design. Lore idea: the mid castle belongs to an unnamed mage whose curse stops players digging into the mid island (mid blocks unbreakable at runtime), so fights can't be dodged by tunnelling.
- [ ] Mid: owner will import their own version of the mid castle and make the mid island a lot larger. Do NOT change the mid build (MidKeep is a placeholder until the import arrives).

## Permission and credit

**Noxcrew (Minecraft Championship) publicly allowed the recreation of this Blizzard Sky Battle map.**
The Blizzard map is an official MCC Sky Battle map (built by Noxcrew for the Minecraft Championship). Noxcrew's
public statement allows existing recreations of it, and this project is exactly that: an existing recreation of
the Blizzard Sky Battle map, built from the reference material in this research pack.

- Credit the map to **Noxcrew / Minecraft Championship** wherever the map is shown, named or shipped.
- Keep this note with the files, the research pack and the built plugin (`game-plugins/SkyBattleMcc`,
  `game-plugins/SkyBattle`), so the permission travels with the work.
- The reference images and frames in this pack remain third-party material from MCC broadcasts and the MCC wiki.
