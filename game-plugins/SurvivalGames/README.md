# McmSurvivalGames (`hungergames`)

MCC-style Survival Games for **MinecraftMondayCore** (Paper 1.21.1, Java 21). This is the MCC tournament's Survival Games; it is not the core's built-in Blitz SG.

## Commands
- `/mcm play hungergames`
- `/mcm map hungergames <id>` — force a procedural map (`city_district`, `woodland_basin`, `harbour_citadel`) or an imported map if one is installed.
- `/mcm skipwait` — skips the pre-game countdown or the grace period.
- `/mcm fast on|off` — cuts countdowns to <= 1 s.

## Maps
- **Procedural maps (always available, ~124-block radius):** `city_district`, `woodland_basin`, `harbour_citadel`. These are placeholders: the owner will redesign them, so layouts and chest counts are not touched by the game logic.
- **Imported maps are NOT installed on this server.** `plugins/McmSurvivalGames/worlds/` does not exist, so every start logs `Loaded 0 imported SG world(s)`. If you add worlds there (`worlds/<id>/map.yml` + world folder, see `ImportedSgLoader`) they can be forced with `/mcm map hungergames <id>`; ids that were prepared for it were `breeze_island`, `holiday_resort`, `teweran_sg1`, `turbulence`, `sg4`, `kalas`. An imported match copies the template into `mcc_hg_<id>` and scans **every** chest inside the map radius (the old 140-block cap is gone).
- `default-map` is empty by default (random map each game). A name that is not an installed map is ignored and a warning is written to the server log.

## Game flow (MCC)
1. **Team spawn pads** (build step). One coloured concrete pad per team on a ring around the map centre (distance 24-48 from the centre, inside the map). Players of a team spawn on distinct blocks of their own pad, 2 blocks apart: a team of up to 4 uses a 5x5 pad with a 2x2 grid, up to 9 a 7x7 pad with 3x3. 10 teams x 4 = 40 distinct spawn blocks, no stacking and no mixing. Sites are scored so pads avoid chests, liquids and buildings; whatever a pad overwrites is journalled (`plugins/McmSurvivalGames/team-pads.journal`) and restored at the end of the game or after a crash.
2. **Countdown** (15 s) -> **Grace** (25 s, no PvP).
3. **Game clock** (`game-seconds`, 5:50 since 2026-12-07), starting when grace ends. **Staged border:** `NEXT SHRINK` (30 s chat warning, bell) -> `SHRINKING` (title `BORDER SHRINKING!`, raid horn) -> ... -> `FINAL SHRINK` -> **Last Stand** (starts when the final shrink ends; max health -0.5 heart every 3 s down to 1 heart).
4. **Overtime.** At 0:00 with two or more teams alive the banner becomes `OVERTIME!` and play continues (border and Last Stand rules keep going) until one team is left. Placements go by the order whole teams are eliminated; there is no tie averaging. A single-team test game has no opponent and ends at 0:00.
5. **Coin crates** (4 per game, coins only, see below).

### HUD
- Boss bar label per phase: `GAME STARTING IN`, `GRACE PERIOD`, `NEXT SHRINK`, `SHRINKING`, `FINAL SHRINK`, `LAST STAND`, `OVERTIME!` (needs the core change below; an older core keeps showing `TIME LEFT`).
- Sidebar: `Map`, `Phase` (plain names), `Players Remaining: n/total`, `Teams: n/total`, `Border: Nm` (red while shrinking).
- Action bar: border alert (`BORDER SHRINKING! Move Nm inward`, `OUTSIDE THE BORDER!`), crate state and distance, Last Stand hearts.
- Compass ("Crate Tracker"): points each player at the nearest coin crate (incoming, landed or being broken), else the map centre.

### Coin crates
- Coins only: breaking a crate pays `coins.airdrop` (180) as a team pool. No items drop (MCC 18+).
- Beam of **force-sent** particles up to 90 blocks (visible across the whole map): white = incoming, green = landed, red = being broken. Break time `crate-break-seconds` (tools do not speed it up).
- There is no separate loot crate / supply drop: MCC removed item airdrops in MCC 18, so the game has exactly one kind of crate.

### Quitting
- A player who quits **drops everything they carry** (the Crate Tracker compass is not dropped). During grace and later only; before grace there is nothing to drop.
- Quit during build / countdown / grace: **not an elimination** (no outlive coins for others, no place in the elimination order).
- Quit during PvP phases: elimination as before (kill credit within 10 s of the last hit).

### Chest refill
Off since 2026-12-07 (owner: the middle refill was too strong): `timings.refill-middle: false`, so there is no refill and no chat / title announcement. With `refill-middle: true` the middle (cornucopia) chests are restocked at `refill-at-elapsed-seconds` after PvP starts (empty slots only; nothing a player stashed is deleted) and the announcement comes back.

### Rounds and border timing (owner 2026-12-07)
- `rounds: 3`. Maps come from `round-maps`; if it lists fewer usable maps than rounds, the rest are filled with other installed imported maps (shuffled), then the generated arenas; if fewer maps exist than rounds, the list repeats in order (never the same map twice in a row when there is more than one). Coins stay MCC's one-game values split by the rounds played (`coins.scale-for-multi-round`), so 3 rounds = a third each.
- Border, ~28 % faster than before to make up for the removed refill (times after GO, i.e. grace start; 25 s grace): first shrink 1:45 -> 2:30 to 55 % of the start radius, final shrink 3:15 -> 5:15 to `last-stand-radius` 20, Last Stand (and the lowering height limit) at 5:15, round timer ends 6:15 (`game-seconds: 350`), then overtime with 2+ teams. Coin crates are announced at 0:35, 1:53, 3:12 and 4:30 of fight time (all before Last Stand).

## Loot table sources (`LootTable.java`)
MCC has never published item weights, stack sizes, items-per-chest or enchant levels. The table therefore contains **only items the research supports**; every number below that MCC does not give is marked *ours*. Sources (all under `game-plugins/research/mcc_archive/`, which is private and not committed):
- **SG1** = `survival_games/sg-1/notes.md` section 1 "Loot" (MCC 31 + Hermit Takeover frames) and its HUD section.
- **SG2** = `survival_games/sg-2/REFERENCE_IMAGES.md` frame `020210` (spectral arrow in the loot set).
- **W31 / WTCC / W19 / W14 / W3** = wiki page `source_hunt/src-3/_verify/Survival_Games.wikitext`, History entries for MCC 31, The Copper Crown, MCC 19, MCC 14, MCC 3.

| Entry | Outer weight | Centre weight | Source |
|---|---|---|---|
| Stone sword | 3 | 1 | SG1 |
| Iron sword | 1 | 3 | SG1 |
| Bow | 2 | 2 | SG1 |
| Arrows, 8-16 (*count ours*; SG1 says "8+") | 3 | 3 | SG1 |
| Spectral arrows, 3-6 (*count ours*) | 1 | 1 | SG2 |
| Fishing rod | 1 | 1 | SG1 |
| Leather helmet / chestplate / leggings / boots (1 each) | 2 each | 1 each | SG1 |
| Chainmail helmet / chestplate / leggings / boots (1 each) | 2 each | 2 each | SG1 |
| Iron helmet / leggings / boots (1 each; **no iron chestplate**) | 1 each | 2 each | SG1, W31 |
| Steak 2-4, cooked porkchop 2-4 (*counts ours*) | 3, 3 | 2, 2 | SG1 |
| Bread 3-5 (*count ours*) | 2 | 1 | SG1 |
| Cake | 1 | 1 | SG1 |
| Golden apple | 1 | 2 | SG1, WTCC |
| Healing potion | 1 | 1 | SG1 |
| Splash healing | 1 | 2 | SG1 |
| Splash harming (weight x2: "frequency of splash damage potions increased") | 2 | 4 | W31 |
| Oak planks 6-10, cobblestone 6-10 (*counts ours*) | 3, 3 | 1, 1 | SG1 |
| Water bucket | 1 | 1 | SG1 |
| Snowballs 4-8 (*count ours*) | 2 | 1 | W19 |
| Oak boat | 1 | 0 | W14 |
| Wind charges 3-6 (*count ours*) | 1 | 1 | WTCC |
| Chorus fruit 2-3 (*count ours*) | 1 | 1 | WTCC |
| **Tactical TNT 1-2 (house item, not MCC)** | 0 | 1 | kept on the owner's instruction |
| **Heavy Mace (house item, not MCC)**: 4% per centre-chest fill, rolled before the other items | - | 4% | kept on the owner's instruction |

*Ours* (not in any MCC source): all weights, the 4-7 (outer) / 6-9 (centre) items per chest, the item counts above, and the outer/centre split itself (the map decides which chests are centre chests; MCC publishes no tiers). **Weights are plugin-chosen, not copied.**

**Absent on purpose.** Elytra (W3), iron chestplate and iron axe (W31), Fire Aspect books (WTCC), and everything no source mentions that the old table had: enchanted books, crossbows (plain or enchanted), tipped arrows, shields, ender pearls, diamond gear, golden armour, axes, cobwebs, lapis, golden carrots, swiftness / regeneration / wind-charged potions. **No chest item is enchanted** because no source gives an enchant level; players enchant at the map's tables with infinite XP. The Copper Crown's copper armour, "sparks" and "orbs" are not implemented (no copper armour in 1.21.1; the other two are unidentifiable in the sources).

## MCC mechanics kept from the wiki
- 25 s grace (MCC 16), 11 minutes (MCC 17), 4 coin crates (MCC 18), crates descend slowly (MCC 19), Last Stand (MCC 25), full saturation at start (MCC 8), infinite-level enchanting (level 99 shown, restored after every enchant or anvil use; since 2026-12-07 lapis is a rare chest drop, not auto-filled: `enchanting.free-lapis`), ~20 unbreakable anvils + 5 bookshelf-free enchanting tables per map (map.yml `anvils:` / `enchanting_tables:`, from `map_build/anvils.py`), a lowering height limit during Last Stand (`border.height-limit`), breakable leaves (MCC P21), boats (MCC 14/16), no friendly fire (MCC 2), `vanilla` combat via OldCombatMechanics for `mcc_hungergames` and `mcc_hg_*`.
- **Coins (base x1.0, core applies the event multiplier):** kill `65`, outlive `3` (per elimination while alive), coin crate `180` (team pool), team placement 1st-10th `[650, 600, 560, 520, 480, 450, 420, 390, 360, 330]` (team pool).

## Configurable defaults that are not MCC facts
`timings.countdown-seconds: 15` (MCC ~15 s observed), `timings.crate-drop-seconds: 20`, `timings.crate-break-seconds: 6` (MCC: "a couple of seconds"), `border.stages` (MCC does not publish its schedule; research: phases of 20-60 s, first shrink about 5 minutes in; defaults 300+45 s to 60 %, 90+40 s to 35 %, 60+30 s to the Last Stand radius), `border.last-stand-radius: 20`, `combat.mace-max-damage: 11.0` (Heavy Mace damage cap, house item), `combat.tnt-fuse-ticks: 45` (Tactical TNT, house item), `combat.kill-assist-window-seconds: 10`.
