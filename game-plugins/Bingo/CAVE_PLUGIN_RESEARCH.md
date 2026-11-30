# Bingo: bigger caves and richer ore on Paper 1.21.1 (research only)

Research date 2026-11-30. Nothing downloaded or installed. Items marked (unverified) come from memory or a single search snippet, not a page I read.

## Headline

No ready-made 1.21.1 pack does both "bigger and more frequent caves" and "more exposed ore" in a configurable, natural-looking way. The ready-made packs are either terrain overhauls (Tectonic), cave-biome packs (Cavernous), or ore-count packs under a restrictive licence (Ore Plus). The best fit is a small datapack of our own that edits vanilla JSON only (noise-cave thresholds plus ore feature counts). Vanilla caves and ore are placed by the vanilla pipeline, so nothing can float: this is why it avoids the BlockPopulator problem.

## Candidates

| Candidate | URL | 1.21.1 | Licence / cost | Caves | Ores | Fit with custom BiomeProvider | Maintenance |
|---|---|---|---|---|---|---|---|
| Tectonic (datapack) | https://modrinth.com/datapack/tectonic | Yes (supported: 1.21.1 and 26.1) | MIT, free | Rewrites terrain; adds underground rivers, lava tunnels. No cave-size knobs mentioned | None | Poor. It replaces terrain/density functions and expects vanilla or Terralith biomes. Our BiomeProvider would fight it | Updated about 3 weeks ago |
| Terratonic | https://modrinth.com/datapack/terratonic | Yes (3.0.14 lists 1.21-1.21.1; changelog notes a caves-too-rare fix) | Not checked | Terralith + Tectonic merge | None | Needs Terralith biomes; conflicts with our provider | Active |
| Cavernous / Cavernous X (patched) | https://modrinth.com/datapack/cavernous , https://modrinth.com/datapack/cavernous-x-patched | Cavernous lists 1.21-1.21.10; X-patched build for 1.21.1 not confirmed | Custom "Interstella" licence (terms not read), free | Adds 14+ cave biomes and structures | Some biomes have extra ore (e.g. icy, volcanic diamonds) | Poor. Cave biomes are keyed to its own biome/climate setup, and a custom BiomeProvider would not place them. Needs command blocks enabled | Discontinued in favour of Cavernous LITE |
| Cavernous LITE | https://modrinth.com/datapack/cavernous-lite | No (lists 1.21.10, 26.x) | ARR, free | New cave biomes, no size controls | Minor | Same problem | 4 months ago |
| Ore Plus | https://modrinth.com/datapack/ore_plus | Yes (1.21-1.21.8, x2 / x4 / Ultra editions) | All rights reserved, free | None | Large count increases (diamond 1 to 8 / 28 / 256 per chunk). No air-exposure change mentioned | Fine. Pure ore feature edits, independent of biomes (but the Ultra edition widens the Y range) | Updated last year |
| Immersive Ores (Planet Minecraft) | https://www.planetminecraft.com/data-pack/immersive-ores-1-21/ | 1.21-era (unverified for .1) | Not checked | None | Ore tweaks | Fine in principle | Unknown |
| Vanilla Caves | https://www.planetminecraft.com/data-pack/vanilla-caves/ | Unconfirmed | Not checked | Disables 1.18 noise caves, enlarges carver caves. Opposite of what we want | None | n/a | Unknown |
| Iris / Terra / OTG | not researched (no 1.21.1 Paper results found) | (unverified) | n/a | Replace the whole generator, so would drop our BiomeProvider/vanilla noise setup | Own configs | Conflicts. Heavy and slow to generate fresh each start | n/a |
| Own minimal datapack (recommended) | We author it | Yes | Ours | Edit `worldgen/noise_settings/overworld.json` and the cave density functions (cheese/spaghetti/noodle thresholds), plus carver probabilities | Edit placed/configured features: more `count`, lower `discard_chance_on_air_exposure` | Works. Uses the vanilla noise generator, which is what we already plug the BiomeProvider into | We maintain it |

Not found: any 1.21.1 pack named "Better Caves" or "Cave Overhaul" that I could confirm. Lithostitched-based packs need the Lithostitched mod/plugin and were not examined.

## Recommendation

**Primary: our own small datapack** (about 10 JSON files, no code, no plugin).
- Cave size and frequency: override the overworld noise settings and the vanilla cave density functions (`worldgen/density_function/overworld/caves/...`). Lower the cheese/spaghetti threshold, raise spaghetti/noodle weights, widen entrance and pillar settings. Ravines and canyons are carvers: raise `probability` in `worldgen/configured_carver/canyon.json` and `cave.json`.
- Ore: for the item-race ores (coal, iron, copper, gold, redstone, diamond, lapis), raise `count` in the matching `worldgen/placed_feature` files and set `discard_chance_on_air_exposure` to 0 in `worldgen/configured_feature/ore_*` so veins stay visible in caves. Keep vein sizes vanilla so they look natural.
- Natural look: vanilla decoration runs after the terrain is final, so ores always sit inside solid stone and never float.

**Backup: Ore Plus "x2" edition** (https://modrinth.com/datapack/ore_plus) for ore only, with vanilla caves. Check its licence (All rights reserved) with the owner before putting it in the repo, and keep a copy out of git.

## How to hook it up for mcc_bingo only

Honest limit: datapack worldgen JSON is a server-wide registry, not per world. On Paper, datapacks load from the main world's `datapacks` folder (or `bukkit.yml`/`paper` settings) and apply to every world using the vanilla overworld generator. This is from my knowledge of how Paper works, not something I verified in a source. So:
1. Put the pack in `<main world>/datapacks/` before startup (the pack cannot be added at `WorldCreator` time).
2. The change affects any other world generated by vanilla overworld settings. If the lobby and other game worlds are void/flat or imported fixed maps, nothing else changes. Check for other fresh vanilla worlds (Sky/Survival-type games) before shipping.
3. If strict isolation is needed, the alternative is a small plugin that supplies a `ChunkGenerator` for `mcc_bingo` that delegates to vanilla noise (`shouldGenerateNoise()` and friends return true) with a pack-defined noise settings key. The Bukkit API in 1.21.1 does not let a plugin select noise settings per world, so this needs NMS and is more work. Not recommended.

## Cost and risk

- Pregeneration: noise-cave and ore edits cost almost nothing extra. Bigger caves slightly raise light and carver work per chunk. Expect small, not multiples.
- Bigger and more frequent noise caves lower the stone available near spawn, and flood or lava can appear in more caves, so test spawn and the world border area with a few seeds.
- Test plan: create `mcc_bingo` on 5 random seeds, fly through, check for floating ore (should be none), and time the first 21x21 chunk area against vanilla.
