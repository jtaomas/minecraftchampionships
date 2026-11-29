# Survival Games audit: ours (`hungergames`) vs MCC Survival Games

Read-only audit, 2026-11-29. No code, config, map or world was changed and no server was touched.

- **What was read:** the whole plugin source (`src/main/java/com/mcm/games/hungergames/*`, 3,680 lines), `README.md`, both configs, the deployed jar (`plugins/McmSurvivalGames.jar`), the core (`plugin-src/com/mcm/MinecraftMondayPlugin.java`, `McmHud.java`, `api/*`), `game-plugins/COINS.md`, the git history, and the server logs (`logs/*.log.gz`).
- **MCC references:** the whole `research/mcc_archive/survival_games/` archive (sg-1, sg-2), `research/hungergames_sg_research.md`, the saved wiki page `research/mcc_archive/source_hunt/src-3/_verify/Survival_Games.wikitext`, the official "candle" stills in `source_hunt/src-4/images/official/candles/survival_games/`, `coin_feedback/R2_VODS.md`, `ANIMATIONS.md` and `VISUAL_REFS.md`. Nothing was fetched from the web; the saved wiki page was enough.
- **Images:** our maps were rendered offline. The map generator classes were taken from the deployed jar and run in a small Java harness in the scratchpad, then drawn with `tools/render_preview.py` and a small numpy ray-caster. The live world `mcc_hungergames/` was copied before it was parsed. It contains **no arena blocks at all** (every saved chunk is air), so the renders come from the generators and not from the world. All images are in `previews/audit/`.

Confidence tags: **[verified]** = read in code, config, logs or the archive. **[measured]** = computed by running the generators offline. **[unverified]** = inference or a single weak source.

---

## 1. Summary verdict

**Our SG copies MCC's rules on paper but not in play.** The rule list is close to MCC: 25 s grace, coin values, 4 coin crates, Last Stand decay, infinite-XP enchanting, team placement by elimination order, no friendly fire, and the MCC 31/TCC loot rules. All of that is correct in the code. What players actually get is a different game, for five reasons:

1. **None of the "real" maps load.** `plugins/McmSurvivalGames/worlds/` does not exist, and every server start logs `Loaded 0 imported SG world(s): []`. `default-map: turbulence` is silently ignored, so **every match runs on one of three procedural maps**, picked at random. The README's claim of six imported maps is wrong for this install.
2. **The procedural maps are thin.** They have 32, 65 and 40 chests, flat open ground, no props or cover, and 250-block straight sightlines. MCC maps are dense toy-towns and forests with hundreds of chests. Visually they read as "a Minecraft SG map". They do not read as MCC.
3. **The game pacing differs from MCC.** The border shrinks continuously from the first second after grace instead of in announced stages. Last Stand starts on a fixed clock. The game hard-stops at 11:00 and averages the placements, where MCC has overtime. The chests refill at 4:30. Coin crates spill diamond gear, where MCC crates give coins only.
4. **The HUD is text-only.** The boss bar always reads `TIME LEFT` (frozen at 11:00 during grace) and the sidebar shows raw enum names (`PHASE: LAST_STAND`). MCC's phase pill (`GRACE PERIOD`, `NEXT SHRINK`, `SHRINKING`, `LAST STAND`, `OVERTIME!`) and its border alerts are all missing.
5. **There are two Survival Games on the server.** The core's built-in Blitz SG (`sg`, 4 minutes, SG4/Kalas) and this plugin (`hungergames`) are separate games. The Minecraft Monday playlist runs **both**, and the aliases `survivalgames`/`hg`/`blitz` start the built-in one. The MCC tournament (`/mcm start mcc`) uses `hungergames`.

The engineering is sound: lifecycle, generation guards, async world copy, coin hand-off and friendly-fire handling are all solid. The fixes are mostly design and content work, and the most visible ones are cheap (section 10).

---

## 2. Rules and timings, side by side

| Rule / phase | MCC (current, MCC 25+) | MCC source | Ours | Our source |
|---|---|---|---|---|
| Format | Teams of 4 (10 teams, 40 players), one round, one life | wiki "Goals"; sg-2 `notes.md` §1 | One round, one life; teams from the core (config `teams.count: 8`, `size: 4` = 32 players) | `SurvivalGamesGame.java:347-352`; core `config.yml:68-69` |
| Pre-game | `GAME STARTING IN: 00:13..00:16` bar (~15 s+); players stand on **team pads**, one coloured pad per team | sg-2 §2; frame `sg-2/frames/024310_dappled-farm_spawn-loot.jpg` | 10 s countdown, frozen in place, a title every second; **24 single pedestals** in a r17 ring | config `countdown-seconds: 10`; `:741-749`, `:875-886`, `:1534-1544` |
| Grace period | 25 s since MCC 16. MCC 31 frames show `GRACE PERIOD 00:29` (conflict, **[unverified]**) | wiki History MCC 16; sg-1 `notes.md` §1 | 25 s; PvP and harmful splashes off; game clock frozen | config `grace-seconds: 25`; `:828-843`, `:888-896` |
| Main game length | **11 minutes + overtime** | wiki infobox ("11 Minutes + Overtime"), History MCC 17 | 660 s after grace, then a **hard stop** `Time's up!` | config `game-seconds: 660`; `:930-932` |
| Whole round (wall clock) | 10:24 (HT) to ~13:40 (MCC 31) from start to results | sg-1 §1 | ~11:35 (10 + 25 + 660 s) plus build time | computed |
| Border shrink | **Staged**: `NEXT SHRINK mm:ss` -> `SHRINKING mm:ss` -> `FINAL SHRINK`, with a 30 s chat warning and a red `BORDER SHRINKING!` toast. First shrink ~5 min in; observed NEXT SHRINK values 01:20..00:02 | sg-2 §1-3; sg-1 §1; frame `024855_dappled-farm_border-alert-hud.jpg` | **One continuous linear shrink** from r124 to r20 over 570 s, starting the second grace ends (~0.18 blocks/s). No warnings, titles or sounds | `:852-854`, `:734-739` |
| Final arena | Larger than the old 1-block point since MCC 25; frames show roughly 40-60 blocks (**[unverified]** estimate) | wiki History MCC 25; frame `025115_dappled-farm_last-stand-overhead.jpg` | r20 (40 blocks across), centred on the spawn plaza | config `border.last-stand-radius: 20` |
| Last Stand trigger | When the final phase/shrink begins; the HUD shows `LAST STAND mm:ss` | wiki "Goals"; sg-2 §6 | Fixed: 90 s before the clock ends | config `last-stand-at-remaining-seconds: 90`; `:919-922` |
| Last Stand decay | -0.5 heart every 3 s, floor 1 heart | wiki | Same: -1 HP every 3 s, floor 2 HP | `:1156-1176` |
| Overtime | Play continues until one team remains; `OVERTIME!` banner | wiki infobox; sg-2 §1, §6 (Snow Down frame) | **None.** At 0 s the game ends; tied teams share an averaged placement pool | `:930-932`, `:1357-1370` |
| Coin crates | 4 per game; a beacon beam marks them, **green when landed, red when broken**; slow descent since MCC 19; "a couple of seconds" to break, tools do not help; **coins only** since MCC 18 | wiki "Goals", History MCC 18/19, Trivia | 4 crates at 35/205/376/546 s after grace (computed), 20 s drop, 6 s break; white/green/red **particle** beam; **drops 5-6 gear items** as well as coins | config `:12-14`; `:757-781`, `:963-1119` |
| Chest refill | None documented in the wiki, notes or frames (**[unverified]** absence) | wiki; sg-1/sg-2 notes | All chests are wiped and re-rolled at 270 s after grace, announced as "UPGRADED LOOT" | config `refill-at-elapsed-seconds: 270`; `:903-908` |
| Respawn / spectating | One life; eliminated players spectate | wiki; HT "HOW TO PLAY" card (sg-1 §1) | Immediate respawn as spectator 14 blocks above the centre; spectators are clamped within map radius + 12 | `:1716-1727`, `:1545-1553` |
| Friendly fire | Off since MCC 2 | wiki History MCC 2 | Off for melee, projectiles, TNT and harmful splash potions | `:1585-1590`, `:1615-1645` |
| Start saturation | Full since MCC 8 | wiki | Full | `:727` |
| XP / enchanting | Infinite levels (the HUD shows level 99) | wiki description; sg-2 §3 | Level 30, restored after every enchant or anvil use; lapis auto-filled | `:728`, `:1660-1706` |
| Starting items | Compass that tracks airdrops | wiki "Goals" | "Crate Tracker" compass, team-coloured leather boots, and an oak boat on boat maps | `:783-802` |
| Breakable world | Leaves (MCC P21); own boats (MCC 16) | wiki History | Leaves (no drops); placed planks, cobblestone, cobwebs; TNT damages players only | `:1803-1869` |
| Combat | **[unverified]** (sg-1 §1 calls it 1.8-style; no source confirms either way) | sg-1 §1 | Modern 1.9+ combat (OldCombatMechanics `vanilla` modeset) | `plugins/OldCombatMechanics/config.yml:111-117` |
| Late join | One life; spectate | wiki | No `onLateJoin`, so the core makes them a spectator until the next game | core `MinecraftMondayPlugin.java:2799-2827` |

**Built-in Blitz SG (core `sg`), for contrast:** 240 s total, 15 s grace, a "Blitz Star" chest at 165 s left, a chest refill at 120 s, a deathmatch teleport at 60 s, a border from 240 to 28 wide over 175 s, a player-tracker compass, and SG4/Kalas maps (`MinecraftMondayPlugin.java:1749-1776`, `:2113-2200`). It is a Hypixel-Blitz-style game, not MCC.

---

## 3. Loot

### What MCC puts in chests
- **Observed (MCC 31, HT, TCC, FS):** iron/chain/leather armour, stone/iron swords, bow and 8+ arrows, fishing rod, steak/porkchop/bread/**cake**, golden apple, healing and splash potions, planks/cobblestone, spectral arrows, TNT and copper items in TCC. Sources: sg-1 `notes.md` §1 "Loot", `sg-1/frames/sg_wocfarm/wocfarm_031044_chest_open_loot_ui.jpg`, sg-2 frame `020740` hotbar.
- **Rule changes (wiki History):** no Elytra (MCC 3); boats (MCC 14); better outer-chest loot (P21); snowballs (MCC 19); no iron chestplates or iron axes, more splash damage potions and armour variety (MCC 31); TCC refresh with copper armour, sparks, orbs, wind charges, chorus fruit and golden apples, and no Fire Aspect books.
- **Crates:** coins only since MCC 18 ("airdrops filled with coins"; "Before MCC 18, airdrops contained regular chest loot, golden apples, and a piece of gear with enchantments...").
- **Chest count:** MCC Live hall-of-fame stat `SG_chests_looted = Quig (133)` in one game (commented out in the wiki source). That implies maps with several hundred chests (**[unverified]** exact count).

### What we put in chests (`LootTable.java`)

| Tier | Items per chest | Pool highlights | Lines |
|---|---|---|---|
| OUTER | 4-7, uniform pick from 45 entries | wood/stone swords, stone axe, bow, crossbows (QC1, Piercing1), arrows, spectral/tipped arrows, snowballs, shield; leather/gold/chain armour; **iron helmet/legs/boots**; wind charges, chorus fruit, boat, cobwebs, food, planks, cobblestone, lapis; splash heal/harm/swiftness; Sharpness/Prot/Power/FF/QC I books | `:81-135` |
| CORNUCOPIA | 6-9 | iron sword, **diamond axe**, crossbows (QC2, Multishot), harming arrows, chain chestplate, iron and **diamond helmet/boots**, golden apple, **ender pearls**, **Tactical TNT**, splash harm x2, heal II, regen, wind-charged potion, level II books; **4% Heavy Mace** per chest fill | `:137-180`, `:52-53` |
| AIRDROP (crate burst) | 5-6 dropped on the ground | **Sharpness I diamond sword, full diamond armour pieces, 2 golden apples, Power II bow**, pearls, TNT, heal II; **15% Heavy Mace** | `:182-206`, `:67-79` |

### Balance consequences
- **Crates snowball the game.** One crate can give a team diamond chestplate + leggings + a Sharpness sword + 2 golden apples **on top of** 180 coins (`:1115-1118`). In MCC the crate is a coin objective only, so contesting it is a gamble, not a gear jackpot.
- **The Heavy Mace is not ultra-rare [measured].** On City District (20 cornucopia-tier chests, filled twice with the refill) plus 4 crate bursts, P(at least one mace per game) = 1 - 0.96^40 x 0.85^4 ≈ **90%**. On Woodland Basin it is ≈ **85%**. The 11-damage cap (`:1592-1599`) makes it equal to a sword crit, and with plentiful wind charges it is a mobility-plus-burst weapon MCC never had.
- **Tactical TNT and the Heavy Mace are house items.** Neither is in MCC (config comments call them "1.21.1 additions").
- **The "UPGRADED LOOT" refill is not upgraded.** `refillActiveChests` re-rolls the same tier tables (`:935-946`), and `LootTable.fill` starts with `inv.clear()` (`LootTable.java:34`). Items a player stashed in a chest are deleted.
- **Missing MCC staples:** fishing rod, cake, water bucket (all seen in MCC hotbars). Lapis in chests is pointless because the table is auto-filled.
- **Level 30 instead of "infinite":** anvil combinations costing 31-39 levels are impossible. MCC shows level 99.
- **Uniform picks:** every item in a pool is equally likely (`LootTable.java:58-61`), so a cornucopia chest is as likely to hold 3 cobwebs as an iron sword. MCC's weighting is unknown, but it is unlikely to be uniform.

---

## 4. Scoring

| Award | MCC (current, MCC 19+) | Source | Our config | COINS.md | Code path |
|---|---|---|---|---|---|
| Kill | 65 | wiki "Coin Rewards" | `coins.kill: 65` | 65 | `ctx.addKillCoins` `:1276-1278` |
| Another player eliminated while you are alive | 3 | wiki | `coins.outlive: 3` | 3 | `ctx.addCoins` to every living player `:1279-1283` |
| Coin crate | 180, shared by the team | wiki; official rules page (COINS.md "R") | `coins.airdrop: 180` | 180 pool | `ctx.addTeamCoins` `:1108-1113` |
| Team placement 1st-10th | 650/600/560/520/480/450/420/390/360/330, by the order whole teams are eliminated | wiki | same list | same | `awardTeamPlacements` `:1336-1380` |
| Team-wipe tick | Chat `[+10.5] Green Geckos was eliminated.` at x1.5 (≈7 base); `[+16] Lime Llamas was eliminated!` at x2.0 (8 base). Not in the wiki | `coin_feedback/R2_VODS.md:107`; sg-2 frame `020740` (**[unverified]** value) | none | none | none |
| Overtime / time-up tie | No tie: overtime decides it | wiki | Living teams split the top N placement pools evenly | n/a | `:1357-1370` |

**Checks:**
- **The kill line matches MCC.** MCC chat shows `[+102]` per kill at x1.5 = 68 = 65 kill + 3 outlive. Our killer is alive when the victim dies, so they also get 65 + 3 = 68. [verified against R2_VODS.md:107]
- **Pools work as intended.** Pools go through `addTeamCoins` (pool / 4 per online member, short-team factor applied), and the event multiplier is applied in the core (`MinecraftMondayPlugin.java:4328-4337`, `:4297-4300`).
- **COINS.md names the wrong id.** It lists the game as `survivalgames` (`COINS.md:189`), but the id is `hungergames`. `/mcm play survivalgames` starts the **built-in Blitz SG** (`MinecraftMondayPlugin.java:678`).
- **Rage-quits pay out.** A disconnect counts as an elimination, so everyone alive gets +3 when someone rage-quits (`:1729-1736`). MCC behaviour here is unknown.
- **Offline members lose their share.** A player offline at game end gets no share of the team placement pool, because `sideMembers` only counts online participants (`MinecraftMondayPlugin.java:4350-4357`).
- **The research doc is outdated.** `hungergames_sg_research.md` §2 still describes the old 10/1/24/40 placeholder scoring.

---

## 5. Maps

### MCC's maps (7 base maps plus reskins; wiki "List of Maps")
- **City Living** (MCC 1-5, R, 23; reskins Snowy Living MCC 19/SD, Easter, Festive). Dense downtown with a tree-lined median, 2-6-storey buildings, neon signs, cars, helipad.
- **World of Cars - Farm** (MCC 6-9, 21, 31, TRE; reskin Dappled Farm in FS). Fields, red barn, windmill, roads with full markings, vehicles.
- **World of Cars - Forest** (MCC 10-25; reskins Copper Forest in TCC, Halloween, Festive). Steep conifer valley, rock ridges, river, roads, coaster.
- **Millionaire Mansions 2** (MCC 14, 16, 29, P21...). Hillside villas, marina, terraced verticality.
- **Cowmercial District** (HT only). Hermitcraft shopping district, signage-heavy.
- **Survival Games 2.0** (AF/Scuffed). Collage of every map with deliberate height seams.
- **Biomefield** (Ender Cup only). 1.17/1.18 block showcase with a purple/teal spawn pavilion.

Common traits (sg-1 §2-3, sg-2 §7-10, `VISUAL_REFS.md:226-234`):
- Footprint of several hundred blocks.
- **Dense props and cover**: cars, fences, hay bales, stalls, lamps, signage.
- Strong road language: white dashes, yellow lines, hazard chevrons.
- Buildings 10-40 blocks tall.
- A **small chest mound at the centre** with **one coloured pad per team** around it.
- Saturated palettes with one dominant ground family.

### Our maps

| Map | Status | Chests [measured] | Spawns | Look |
|---|---|---|---|---|
| `city_district` (procedural) | **Live** (random pick) | 65 (20 cornucopia-tier, 45 outer) | 24 pedestals r17 | Grey grid, 2-3-storey box buildings, empty corner blocks, no props |
| `woodland_basin` (procedural) | **Live** | **32 (15 / 17)** | 24 pedestals r16 | Rolling grass, ~30 round trees, a river, 5 landmarks; mostly empty |
| `harbour_citadel` (procedural) | **Live** | 40 (19 / 21) | 24 pedestals r16 | Water ring, 3 ships, lighthouse, large flat grey quadrants |
| `turbulence`, `breeze_island`, `holiday_resort`, `teweran_sg1`, `sg4`, `kalas` (imported) | **Not installed.** `plugins/McmSurvivalGames/worlds/` is missing; every start logs `Loaded 0 imported SG world(s)` | n/a | n/a | n/a |
| SG4 / Kalas (core Blitz `sg`, worlds `sg4_world`, `sg_world`) | Used only by the built-in Blitz game | n/a | ring of N | Third-party real SG maps |

Each procedural map is 248 blocks across (border r124, `config.yml:19`) and is built in 6-17 server ticks (185k-564k block writes at 35,000 per tick). The generators themselves take 3-21 ms plus 9-14 ms for the diff [measured, off-server].

### Images (all in `previews/audit/`)

| File | What it shows |
|---|---|
| `compare_overview.png` | MCC wiki renders (Forest, Dappled Farm, Snowy Living) above our three maps top-down with every chest and spawn marked. The density gap is obvious. |
| `compare_spawn_centre.png` | MCC FS start (team pads, small centre mound) next to our City District spawn ring and 12-chest cornucopia. |
| `compare_eye_level.png` | MCC Dappled Farm main street and the Forest overview next to our City District avenue and Woodland Basin at eye level. |
| `compare_last_stand.png` | MCC Last Stand overhead next to our r20 final area. |
| `compare_hud.png` | MCC HUD (phase pill, border toast, top-5 coin panel) next to a **mockup of our HUD built from the code strings** (labelled as such; not a screenshot). |
| `ours_<map>_top_annotated.png` (x3) | Top-down, 4 px per block, with chests by tier, pedestals, the start border (blue) and the Last Stand border (red). |
| `ours_<map>_top.png` (x3) | Plain top-down from `tools/render_preview.py`. |
| `ours_city_district_eye_spawn.png`, `..._eye_outward.png`, `ours_woodland_basin_eye_spawn.png`, `..._eye_outward.png`, `ours_harbour_citadel_eye_outward.png` | Eye-level views (1.62 m above a pedestal). |
| `ours_<map>_centre_overhead.png` (x3) | The spawn ring and cornucopia from 30 blocks up. |
| `ours_hud_mockup.png` | The HUD mockup on its own. |
| (already in `previews/`) `city_district_iso.png`, `woodland_basin_iso.png`, `harbour_citadel_iso.png` | Earlier isometric renders. |

Eye-level renders draw iron bars and lamps as full blocks and have no textures, so they are slightly harsher than in game.

### Look and layout findings
- **Density.** The MCC frames are full of props at every scale. Ours are empty boxes on flat ground (`compare_eye_level.png`). City District has four large empty grey corner blocks. Harbour Citadel is about 40% flat grey stone. Woodland Basin is mostly open grass.
- **Sightlines.** City District's two 11-wide avenues run straight across the whole map (248 blocks) with nothing in the way, so bows dominate. MCC streets are broken up by cars, medians, lamps and fences.
- **Verticality.** Our buildings are 2-3 storeys with roof chests. Woodland has gentle noise hills. Harbour is flat apart from the lighthouse and ship masts. MCC Forest and MM2 have 15-30-block ridges and slopes.
- **Centre.** Ours is a quartz/gold monument with 12 chests inside a ring of 24 pedestals, all within 4-7 blocks. The spawn ring sits inside the final r20 Last Stand circle, so the first and last fights happen on the same plaza. MCC's centre is a small mound with team pads 15-40 blocks out on varied ground.
- **Chest placement.** The chests cluster in the centre and in a few buildings (2-3 per building). There are almost none in the open, so whole quadrants hold no loot (`ours_woodland_basin_top_annotated.png`: 17 outer chests on about 48,000 m²).
- **Palette.** City is mostly grey concrete and stone brick. Woodland is uniform green. Harbour is blue and grey. None has MCC's "one dominant ground + saturated accents + high-contrast gameplay colour" discipline (sg-2 §10).

---

## 6. HUD and feel

| Element | MCC | Ours |
|---|---|---|
| Top-centre timer | Phase pill: `GAME STARTING IN`, `GRACE PERIOD`, `NEXT SHRINK`, `SHRINKING`, `FINAL SHRINK`, `LAST STAND`, `OVERTIME!` | Core boss bar always reads `TIME LEFT: mm:ss` (`MinecraftMondayPlugin.java:3850`). During grace it is **frozen at 11:00** (`:889`). During the countdown it is always full (`:876`). |
| Team strip | 10 team icons, skull when a team is out | None |
| Sidebar | `MCC: EVENT (n/8): SURVIVAL GAMES`, `MAP`, `PLAYERS REMAINING: n/40`, top-5 `GAME COINS (xN)` | Core sidebar with `MAP: city district`, `PHASE: GRACE` / `LAST_STAND` (raw enum names, `:1256`), `ALIVE: n` (no `/total`), `BORDER: 87m`, coin rows. The title says "Hunger Games (SG)" (`:206-208`), where MCC says "Survival Games". |
| Border | Red striped curtain (vanilla border visual, same in ours); 30 s chat warning; red `BORDER SHRINKING!` toast and siren | Vanilla red border; no warning, title or sound; the action bar shows `Border: 87m` |
| Crates | Real beacon beam visible across the map; per-player chat distance (`Airdrop incoming 56 blocks from you!`, `looted by X 40 blocks from you`); yellow crate with a `Break!` prompt | DUST particles in a 34-block column, **only sent to players within ~32 blocks** (`:1084-1089`, non-forced `spawnParticle`); chat gives global x,y,z; a barrel block; break progress on the action bar |
| Kill feedback | `ELIMINATION!` banner, `[+N]` chat, team-wipe line | Core `CoinFeedback` banner and `[+N]` (shared with the other games); team-eliminated broadcast `:1289-1290` |
| Sounds | MCC custom set (`border.ogg` etc.) | Vanilla: dragon growl at go (`:838`), wither spawn at PvP (`:849`), wither ambient at Last Stand (`:1152`), note-block bass on each decay (`:1173`) |
| Intro | Logo card and `HOW TO PLAY` pages | Core title card only (`ANIMATIONS.md` C2: `missing`) |

**Feel.** Ours plays like a generic 1.21 SG with MCC numbers. It has the long grace-free sprint to the centre, a slow constant squeeze, gear crates that decide fights, and a sudden end at 11:00. MCC's rhythm is tension and release: shrink warnings, staged pushes, contested coin crates, then a Last Stand that runs into overtime. The HUD is where most of the "MCC" feeling comes from, and it is the weakest part of ours.

---

## 7. What works

- **Coin values and their hand-off match MCC exactly.** Kill 65, outlive 3, crate 180 pool, placements 650-330 by elimination order. Kill coins go through `addKillCoins`, so the core's ELIMINATION banner fires. Pools go through `addTeamCoins` with the MCC per-member split.
- **Kill credit for indirect deaths.** A death within 10 s of being hit (knockback, border, fall, TNT, potions) credits the last enemy, and so does a combat-log quit (`:1296-1303`).
- **Friendly fire is fully off.** Melee, arrows, tipped arrows, TNT (via `TNTPrimed.setSource`) and harmful splash potions (intensity set to 0 for teammates) are all blocked.
- **The rules MCC documents are honoured:** 25 s grace, full saturation, infinite-XP enchanting with auto-lapis (secondary slot locked and cleared on close, so no lapis dupes), the Last Stand decay values, breakable leaves, boats, snowballs, wind charges, chorus fruit, no iron chestplate/axe and no Fire Aspect.
- **Lifecycle is robust.** A `buildGeneration` guard runs on every async and scheduled step. `stop()` and `finish()` are kept separate as the API requires. Imported worlds are copied off-thread, then unloaded and deleted after the game. Legacy NaN-velocity entities and mobs are purged on load. Max health is reset on death, respawn, quit and end, and the core also resets it on join (`sanitizeAttributes`).
- **Procedural maps rebuild cleanly every game.** The full diff is reapplied, so broken leaves and placed blocks are restored. TNT never damages terrain.
- **Teammates spawn on adjacent pedestals** (`:698-713`).
- **Admin hooks work:** `skipWait` (countdown and grace), `forceNextMap`, `currentMap`, and fast-test via `Waits.seconds`.
- **The generators are fast:** under 40 ms total per map [measured].

---

## 8. What does not work (design level)

1. **The real-map path is dead on this server.** The default map `turbulence` does not exist and nothing warns about it.
2. **No overtime.** Time-up splits first place.
3. **Continuous border instead of staged shrinks.** No warnings. Last Stand runs on a fixed clock.
4. **Coin crates are gear piñatas, not coin objectives.** Their beam cannot be seen from beyond ~32 blocks.
5. **Chest density is 3-10x too low, and the maps are flat and empty.**
6. **The HUD has no phase timer**, so grace shows a frozen 11:00.
7. **Two separate SG games** share aliases and both run in the Minecraft Monday playlist.
8. **24 pedestals for up to 32 configured players**, and no team pads.
9. **The house items (Heavy Mace, Tactical TNT) are common, not rare**, and change the combat meta away from MCC.

---

## 9. Every pre-existing problem found

Severity: **H** = changes outcomes or blocks intended behaviour; **M** = noticeable in play; **L** = edge case, polish or docs. All line numbers are in `game-plugins/SurvivalGames/src/main/java/com/mcm/games/hungergames/SurvivalGamesGame.java` unless another file is named.

| # | Sev | Problem | Where | How we know |
|---|---|---|---|---|
| 1 | H | **No imported maps are loaded.** The `worlds/` folder is missing from `plugins/McmSurvivalGames/`, so `default-map: turbulence` silently falls through to a random procedural map. The README lists six imported maps as available. | config `:4-5`; `:328-344`; `SurvivalGamesPlugin.java:29-34`; `README.md:11-19` | `ls plugins/McmSurvivalGames` shows only config.yml; every `logs/2026-11-29-*.log.gz` and `latest.log` contains `Loaded 0 imported SG world(s): []`; `git log --all -- plugins/McmSurvivalGames/worlds` is empty |
| 2 | H | **Two SG games.** The built-in Blitz `sg` and `hungergames` are both in the Minecraft Monday `championship-playlist`. The aliases `survivalgames`, `hg` and `blitz` resolve to the built-in game. | core `config.yml:35`, `:45`; `MinecraftMondayPlugin.java:57`, `:678`, `:1034`, `:2113-2200` | Read code and config; `startById` checks external ids first, then `parseGame` (`:4095-4102`) |
| 3 | H | **No overtime.** The game ends at 0 s and living teams share averaged placement pools. | `:930-932`, `:1357-1370` | Code; MCC wiki infobox and sg-2 §6 |
| 4 | H | **Coin crates drop gear** (diamond armour, Sharpness sword, 2 golden apples, 15% mace). MCC crates are coins-only since MCC 18. | `:1115-1118`; `LootTable.java:67-79`, `:182-206` | Code; wiki Trivia and History MCC 18 |
| 5 | H | **Chest density is far below MCC:** 32 (Woodland, only 17 outer), 65 (City) and 40 (Harbour) for up to 32 players. | map generators; `ours_*_top_annotated.png` | Measured with the offline harness; wiki HoF stat (Quig 133 chests looted, commented out) |
| 6 | M | **Crate "beacon" particles are not forced**, so clients beyond ~32 blocks never receive them and the beam is invisible from a distance. | `:1084-1089` | Paper/vanilla `spawnParticle` without `force` only sends to players within 32 blocks. **Not tested in game.** |
| 7 | M | **The border shrinks linearly from grace end to r20**, with no staged phases or warnings. Map corners (r > ~100) are outside the border by about 2 minutes in, and the border is at r≈75 by the refill. | `:852-854`; config `:19-20` | Code; computed rate (124-20)/570 = 0.18 blocks/s |
| 8 | M | **Last Stand runs on a fixed clock** (90 s left), not after the final shrink, and it ends at time-up. | `:919-922` | Code; wiki and sg-2 §6 |
| 9 | M | **The refill is mislabelled and destructive.** It is announced as "UPGRADED LOOT" but re-rolls the same tiers, and it deletes stashed items. MCC has no documented refill. | `:903-908`, `:935-946`; `LootTable.java:34` | Code |
| 10 | M | **24 pedestals but up to 32 players** (8 teams x 4). Players 25-32 are stacked 0.35 blocks off pedestals 0-7, mixing teams. There are no team pads. | `:714-720`; `CityDistrictMap.java:122-128` (all maps add 24) | Code; core `config.yml:68-69`; MCC frame 024310 |
| 11 | M | **The Heavy Mace appears in ~85-90% of games**, although the README and comments say "ultra-rare". | `LootTable.java:52-56`, `:72-74` | Computed from tier counts [measured] |
| 12 | M | **The compass does not track the nearest crate.** It targets the first BREAKING crate, else the first LANDED one, else the first in the list, and a landed crate nobody breaks stays the target for the rest of the game. | `:1235-1243`, `:1186-1190` | Code; MCC: "tracks nearest airdrop" (sg-2 §3) |
| 13 | M | **Boss bar frozen at 11:00 during grace.** The countdown bar never drains, the label is always `TIME LEFT`, and the sidebar shows raw enum names. | `:876`, `:889`, `:1256`; core `MinecraftMondayPlugin.java:3850` | Code |
| 14 | M | **Quit handling.** A quitter's inventory vanishes instead of dropping. A quit counts as an elimination (outlive coins for everyone alive) even during BUILDING/COUNTDOWN, and can end the game before it starts through `checkWinCondition`. | `:1729-1736`, `:1263-1294`, `:1321-1334` | Code |
| 15 | L-M | **Ghost-player window.** A player who joins between `start()` and `onArenaBuilt()` is teleported and kitted (`ctx.sides()` is re-read at `:701`) but is not in `alive`/`sideOfPlayer` (filled at `:347-352`). They cannot be eliminated (`:1264`), have no friendly-fire protection (`:1585-1590`, null side) and cannot break crates (`:1764`). The window is about 1 s on procedural maps and longer on imported ones. | as listed | Code reading; not reproduced |
| 16 | L-M | **The procedural arena diff lives in memory only.** `prevOccupied` is empty after a restart, so if the next game picks a different map the old map's blocks stay where the new map has air. World autosave is on for `mcc_hungergames`. | `ArenaBuilder.java:296-297`, `:344-347`; `SgCanvas.java:239-262` | Code. Latent: the on-disk world currently has no arena blocks (scanned copy). |
| 17 | L | **The imported chest scan is capped at r140**, but imported radii are 220-250, so outer chests are never filled or refilled. The tier is decided by distance ≤ 20 only. | `:132`, `:450`, `:499` | Code; README radii. Dead path today (#1). |
| 18 | L | **Gold block left behind.** When a crate's base is not solid, a GOLD_BLOCK is placed under it and is never removed (it is not tracked and not in the canvas diff). | `:1023-1026` | Code |
| 19 | L | **Map airdrop spots are unused.** The generators register crate spots, but crates land at random positions instead. | `SgCanvas.java:182-184`; `ArenaBuilder.java:312-314` (no callers) | Code; harness shows 6-7 spots per map |
| 20 | L | **The level-30 cap blocks 31-39-level anvil combinations.** Lapis in chests is useless. | `:131`, `:728`; `LootTable.java:123` | Code; MCC shows level 99 (sg-2 §3) |
| 21 | L | **Breaking a crate means "click once, stand within 4.5 blocks for 6 s".** Any enemy hit resets progress to 0. MCC says "a couple of seconds". | `:1042-1082`, `:1603-1612` | Code; wiki |
| 22 | L | **Kill-credit records are not filtered for cancellation.** `lastAttacker` is recorded even if another plugin cancels the hit (no `ignoreCancelled`, NORMAL priority). | `:1565-1601` | Code |
| 23 | L | **One online team blocks the win check.** With ≤ 1 side online, `checkWinCondition` and placements are skipped, so the game runs the full 11 minutes. | `:1323`, `:1337` | Code (intended for tests; it also hits real games where only one team is online) |
| 24 | L | **35,000 block writes per tick at build time** (6-17 ticks of heavy work), so expect a short TPS dip at each game start. | `ArenaBuilder.java:294`, `:350-371` | Measured edit counts; TPS impact **[unverified]** |
| 25 | L | **End-of-game cleanup deletes every non-player entity** in the game world. That is fine for the void world, but any future Map Edit decorations (item frames, armour stands) would be wiped. | `:1423-1427`, `:1512-1516` | Code |
| 26 | L | **Hard snap for spectators.** Spectators past radius + 12 are teleported to the centre instead of being stopped at the edge. | `:1545-1553` | Code |
| 27 | L | **No MCC team-wipe coin tick.** MCC shows about 7 base coins to survivors when a team is wiped. | n/a | `coin_feedback/R2_VODS.md:107` **[unverified value]** |
| 28 | L | **Naming drift.** The id is `hungergames`, the display name "Hunger Games (SG)", the plugin McmSurvivalGames, and COINS.md says `survivalgames`. MCC calls the game "Survival Games". | `:200-208`; `COINS.md:189` | Read |
| 29 | L | **Doc drift.** `hungergames_sg_research.md` describes a player-tracker compass, 10/1/24/40 scoring and a 60 s deathmatch, none of which exist. README says the procedural maps are ~124 radius (true) but promotes the imported maps as default. | `research/hungergames_sg_research.md:11-31`; `README.md` | Read |
| 30 | L | **Free armour point.** The starter team-coloured leather boots give +1 armour that MCC players do not get. | `:796-801` | Code; MCC start-of-game frames show empty armour (**[unverified]**) |
| 31 | L | **Multiverse warning at boot.** Multiverse logged `Failed to autoload world 'mcc_hungergames': WORLD_FOLDER_INVALID`. The plugin then creates the world itself, so this is harmless but noisy. | `logs/2026-11-29-1.log.gz` 14:20:37 | Log |
| 32 | L | **Stale build output.** `target/McmSurvivalGames.jar` (Nov 26) differs from the deployed jar (Nov 28, md5 `da71eaf9...`). The deployed jar's config matches the server config and its map classes produce the same maps as the target classes. | file dates and md5 | Checked |

Not found to be a problem:
- Lapis duplication.
- Friendly-fire leaks via projectiles, TNT or potions.
- Max health stuck after a crash (the core resets it on join).
- Item drops from broken leaves.
- TNT terrain damage.
- Chunk-loading stalls in the void world.
- Map generation cost.

---

## 10. Prioritised fix list

### Quick wins (minutes to an hour each, config or small code)
1. **Pick a real default map.** Set `default-map: ""` (or `city_district`) until imported worlds exist, and log a warning when `default-map` is unknown (`:328-336`). Fix the README.
2. **Coins-only crates, to match MCC.** Remove the gear burst at `:1115-1118`, or gate it behind a config flag that defaults to off.
3. **Make the crate beam visible.** Use `spawnParticle(..., force=true)` at `:1087`, or place a real beacon/end-gateway beam under the crate.
4. **Fix the refill.** Set `refill-at-elapsed-seconds: 0` to match MCC, or at least stop announcing "UPGRADED" and stop deleting stashed items.
5. **Tone down the house items.** Drop the Heavy Mace to ≤ 0.5% per chest and 0% in crates (or remove it), and decide on Tactical TNT.
6. **Grace timer on the boss bar.** Call `ctx.setTimer(phaseSecondsLeft, grace)` during grace, show friendly phase names in the sidebar, and add `PLAYERS REMAINING: n/total` and `TEAMS ALIVE`.
7. **Compass to the nearest active crate**, per player.
8. **One SG for Minecraft Monday.** Remove either `sg` or `hungergames` from `championship-playlist`, point the `survivalgames`/`hg` aliases at `hungergames` (or rename), and fix the id in COINS.md.
9. **Raise the XP level** to 39 or 99 (`INFINITE_XP_LEVEL`).

### Medium (a few hours each)
10. **Overtime.** At 0 s with more than one team alive, keep the Last Stand and the border going, show `OVERTIME!`, and end only when one team remains (delete the tie-averaging).
11. **Staged border.** Use 4-5 shrink steps with `NEXT SHRINK` / `SHRINKING` / `FINAL SHRINK` labels, a 30 s chat warning, a `BORDER SHRINKING!` title and sound, a first shrink around 3-5 minutes in, and Last Stand at the start of the final step.
12. **Team pads.** Use one coloured pad per team (10 pads) 20-35 blocks from the centre, sized for 4, which supports 40 players and removes the stacking.
13. **Quit and rejoin.** Drop the inventory on quit; ignore quits before ACTIVE (no elimination, no coins); add `onLateJoin` that returns a rejoiner to their pedestal during COUNTDOWN.
14. **Snapshot `alive` in `onArenaBuilt`**, the same moment players are teleported, to close the ghost-player window.
15. **Clear the full canvas volume** on the first build after a restart, or persist `prevOccupied`.
16. **Chest density.** Aim for 3-5x more outer chests (100-200 per map), spread into the open (crates, stalls, hay piles), and weight the loot tables instead of picking uniformly.

### Large (days)
17. **Rebuild or replace the maps to MCC density.** Add props and cover every 5-10 blocks, break up sightlines, add 10-30-block verticality, and give each map a distinct landmark. Alternatively, install the imported real maps properly: create `worlds/<id>/map.yml`, raise the scan cap to the map radius, and add tier tagging per POI.
18. **MCC HUD.** Add a core API so a game can set the boss-bar label (phase pill), plus a team-icon strip, the border toast and per-player crate distance messages.
19. **Retire or relabel the built-in Blitz SG** so there is one Survival Games.

---

## 11. Open questions for the owner

1. **Which Survival Games should Minecraft Monday `/mcm start` run:** the built-in Blitz (`sg`), `hungergames`, or both (the current state)?
2. **Do the imported maps exist somewhere** (Turbulence, Breeze Island, Holiday Resort, Teweran, SG4, Kalas map.yml folders)? Should they be installed on this server, or should the README drop them?
3. **Should crates be coins-only like MCC**, or do you want the gear burst as a house rule?
4. **Keep, nerf or remove** the Heavy Mace and Tactical TNT?
5. **Overtime and a staged border:** go MCC-exact, or keep the 11-minute hard stop to protect the tournament schedule?
6. **How many players should one SG hold:** 24, 32 (current team config) or 40 (MCC)?
7. **Keep the chest refill at 4:30?** MCC does not appear to have one.
8. **Combat model:** keep modern 1.9+ (current), or switch SG to old-style combat? MCC's model is unverified in the archive.
9. **When a player disconnects mid-game,** should their items drop, and should a rejoin during the countdown put them back in?
10. **Map direction:** densify the three procedural maps, or invest in hand-built or imported maps closer to City Living and World of Cars?
