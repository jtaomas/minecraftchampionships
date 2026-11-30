# Sky Battle (plugin McmWizardBattle, game id `wizardbattle`)

Display name "Sky Battle" everywhere players see it. The internal game id stays `skyblockle` (core config playlists reference it). Start with `/mcm play wizardbattle`. World: `mcc_wizardbattle` (void world).

This plugin is the old Sky Blockle game engine on the **Sky Battle map** built by the owner's friend (`game-plugins/SkyBattle`, plugin McmSkyBattle). The old Sky Blockle map generator, its loot.yml and previews were removed.

## What is shared
- McmSkyBattle supplies the pure-Java generator (`SkyBattleMap`, `Islands`, `SkyModel`) and loot (`Loot`). McmWizardBattle compiles against `../SkyBattle/target/McmSkyBattle.jar` (system scope; build SkyBattle first) and has `depend: [MinecraftMondayCore, McmSkyBattle]` at runtime. McmSkyBattle keeps its own Map Edit view entries.
- `SbMap` wraps `SkyModel` in the engine's `MapModel` (team i = wedge i = spawn island i; centre = mid island; rings mid / spawn 220 / outer ~272).
- `SbLoot` fills chests from `Loot.TABLES` (mid dealt across its chests, spawn chests identical, dungeon reward chests), builds items (enchants, potions, worn gear, spell items).
- `SbFeatures`: log traders (villagers, 10 logs for lava / ice / sapling), mooshrooms on Mycel Knoll, dungeon guardians (spawn when a player nears, reward chest locked until they are dead), Soul Altar (step in the fire: half health + hunger to 3 bars; revives a random dead teammate, or a reward if nobody is dead; once per altar), spell items (charges and thrown bursts).

## Engine (unchanged)
One life, graves, kill credit (10 s), coins 70 / 10 / 150, border schedule + damage, cleanup of every touched chunk, boss bar / sidebar / action bar HUD, `/wzb respawn`. Nether portals and ender chests are blocked (`world.block-portals`).

## Border (config `border.points`, tokens `map`, `spawn`, `mid`, `outer`)
0:00 map+8 (~280), 6:00 start, 7:00 spawn ring edge (236), 9:00 shrink to 175, 12:00 to 120, 14:30 to 75, 16:30 to mid+10, LAST STAND from 16:30. Damage 1 to 4 per second.

## Admin
`/wzb build [teams] [seed]`, `tp`, `info`, `loot <table>`, `clear`, `reload`, `respawn`. `map.seed` in config fixes the seed (0 = random).

## Missing vs the Sky Battle design
Mid blocks are not unbreakable; Dune Spire suspicious-sand dig sites are not in the generator, so only the brush chest works; no invisibility-except-boots; Witch Hut island not built yet; spell effects are simple potion effects.
