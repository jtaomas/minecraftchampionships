# MCC Sky Battle - 1:1 gameplay spec (build-ready, for tonight)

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

Target: the current MCC version (Skymart era, MCC FS onward, scoring "MCC 30"). Gameplay only, not the map.
Tags: W1 = https://mcchampionship.wiki.gg/wiki/Sky_Battle (also saved at research/mcc_archive/sky_battle/sb-2/downloads/mcc-wiki_sky-battle.html); R-SB1/R-SB2 = research/mcc_archive/sky_battle/sb-1|sb-2 notes.md and frames; MCCI = https://mccisland.wiki/Sky_Battle (MCC Island version, a different product, used only as a hint); ENG = our SkyBlockle engine (game-plugins/SkyBlockle); COINS = game-plugins/COINS.md; GUESS = unknown - our guess.
Status: CONFIRMED = stated by W1 or seen in frames; UNKNOWN = no public source found (wiki rules pages mcchampionship.com and fandom were 403/402).

## 0. Big finding
Real MCC Sky Battle is NOT what our engine currently does. Ours is an 18-minute single-round skyblock/loot-island game (Sky Blockle rules, coins 70/10/150). Real Sky Battle is 3 rounds x 4 minutes of last-team-standing with infinite blocks, team-wide Skymart upgrades bought with gold/diamonds, team barrels, and a 3-axis shrinking border plus overtime. W1 itself says Sky Battle replaced Skyblockle.

## 1. Round structure
| Item | Value | Tag |
|---|---|---|
| Rounds | 3, same map, same teams | W1 CONFIRMED |
| Round length | 4:00 countdown timer, then Overtime if 2+ teams alive | W1, R-SB2 CONFIRMED |
| Pre-round | maroon "Round N" title card, then "STARTING ROUND IN: 00:14" countdown (14 s seen, ~8 s also seen) with players frozen in spawn pods | R-SB1/SB2 frames. Use 10-14 s |
| Grace / PvP delay | none documented; fights start on release | UNKNOWN - GUESS none (engine currently 0) |
| Teams | 10 teams x 4 = 40 (event); our teams as configured | R-SB2 |
| End of round | last team with a living player wins; survivors of that team share the survival pay | W1 CONFIRMED |
| Overtime | triggered at 0:00 with 2+ teams alive; border (all axes) no longer exists; last team standing wins | W1 CONFIRMED. No overtime time limit known; GUESS cap 3:00 then draw, only as a safety |
| Tiebreak | none needed (overtime replaces it). If cap hit: GUESS more players alive then more kills | GUESS |
| Dead players | spectate; can still use the Skymart shop and team purchases | W1 CONFIRMED |
| Win with several teams | impossible since overtime was introduced (older MCC P21 had it) | W1 trivia |

## 2. Start kit
CONFIRMED by W1: teams have "access to resources and infinite blocks"; Skymart starter tiers: Wooden Sword, no chestplate, Leather Pants (W1 table; R-SB2 notes list Leather leggings), Leather Boots, Iron Pickaxe Efficiency III.
- Armour: leather leggings + leather boots, no chestplate (W1).
- Weapon: wooden sword (W1). Pickaxe: iron, Efficiency III (W1).
- Blocks: infinite placeable blocks, team-coloured (R-SB1 frames show 64 stack, concrete-like team colour; MCCI says infinite concrete). Implement: refill the block slot to 64 on place; offhand also shows blocks in some frames (R-SB1). Block type = team concrete. Tag: infinite W1; type R-SB1/MCCI inferred.
- Food: UNKNOWN. MCCI kit has 8 steak, bow, 2 arrows, stone sword, iron chestplate (different version). GUESS: 8 cooked beef is NOT confirmed for event version; no hunger drain is safest (see section 6).
- Bow/arrows: not in the start kit (bow costs 30 gold in shop, W1).
- Per-round difference: kit and team upgrades reset each round (upgrades "persist for the round", R-SB1 notes; resetting each round is GUESS-consistent).
- Hat: one of three per round per player, 2 diamonds (W1).

## 3. Chests / barrels / loot
CONFIRMED by W1: loot comes from BARRELS; opening gives the whole team the loot ("You received loot from a Team Barrel opened by X", R-SB1 frame text). Items from loot can no longer be shared between teammates (MCC FS). Skymart remix: barrels spawn and are given to the whole team.
- Locations: gold-block + barrel stops on the outer island belt, barrel/chest at team spawn island, best loot at centre (R-SB1 structural grammar, frames: spawn pod chest in Classic, pillar chest in Blizzard). Counts of barrels and items per barrel: UNKNOWN.
- Loot item categories seen/listed: potions/orbs, golden apples, cobwebs, TNT, creeper eggs, anvils (W1); swords, armour, arrows, snowballs, scaffolding, ender pearls, crossbows (R-SB1 frames); fishing rods (since MCC 14, W1 history).
- Full loot table with counts/enchants/frequencies: UNKNOWN. Proposed table (GUESS, tiered like MCCI chests, which are the nearest public data; MCCI = Iron Sword, Iron leggings/boots, arrows, snowballs, creeper eggs, TNT at spawn tier; diamond gear, cobwebs, more TNT mid; Blast Protection IV iron pieces, golden apple, scaffolding rare; enchanted stone sword/bow, rods, lava bucket, diamond gear epic; diamond armour/axe, crossbow, ender pearls centre):
  - Spawn barrel (3-5 stacks, GUESS): arrows 8-16 (w3), snowballs 8-16 (w3), TNT 2-4 (w2), creeper egg 1-2 (w2), cobweb 4-8 (w2), iron leggings or boots (w1), splash health (w1).
  - Outer belt barrel (GUESS): above + iron sword (w1), golden apple 1 (w1), anvil 1 (w1), potion of speed/strength (w1), fishing rod (w1).
  - Centre barrel (GUESS): diamond chestplate/leggings/boots (w2 each), enchanted bow Power I (w1), crossbow (w1), ender pearl 2-4 (w2), golden apple 2-3 (w2), TNT 6-10 (w2), scaffolding 16 (w1), lava bucket (w1).
- Refills: none documented. GUESS none within a round.
- Gold/diamond nodes: gold ore = 5 gold, raw gold = 10, gold block = 25; diamond ore = 1 diamond, diamond block = 9 diamonds; +1 diamond per kill (W1 CONFIRMED). Nodes are placed blocks players mine with the pickaxe; the break event gives currency instead of an item.
- Gold currency is team-level for upgrades? Upgrades affect the whole team (W1); gold wallet per player vs shared is UNKNOWN (frames show per-player gold/diamond counts above hotbar, R-SB1). Implement per-player wallet, team-wide upgrades.

## 4. Skymart shop and special items (W1 CONFIRMED prices)
Opened by a hotbar item/NPC; UI not captured (UNKNOWN) - build a chest GUI. Chat line on purchase: "purchased <Item> for <N> Gold!" (R-SB1 frame).
| Slot | Starter | I | II | III | IV |
|---|---|---|---|---|---|
| Sword | Wooden | Golden 40 | Stone 80 | Iron 160 | Diamond 300 |
| Chestplate | none | Leather 30 | Chainmail 60 | Iron 120 | Diamond 240 |
| Leggings | Leather | Chainmail 60 | Iron 120 | Diamond 240 | - |
| Boots | Leather | Chainmail FF I 30 | Iron FF II 60 | Diamond FF III 120 | - |
| Pickaxe | Iron Eff III | Diamond Eff III 50 | Golden Eff X 100 | - | - |
(W1 text lists leggings Tier I as Leather Pants 30 / chain 60 etc.; tables differ slightly between W1 and R-SB2: use R-SB2 values above, flagged ambiguity on leggings.)
- Upgrades apply to the whole team and persist for the round, even for eliminated teammates (W1).
- Items: Fishing Rod 40 gold (15 before MCC AZ), Bow 30, Crossbow Quick Charge I 60 (W1).
- Hats (2 diamonds each, max one per round, not giftable): Archer's Hood = +1 arrow every 6 s, max 5 arrows; Foam Helmet = +2 hearts while worn; Sharp Helmet = Sharpness I on your sword (W1). Skymart remix also mentions slow falling hat (W1 remix text); not in current list.
- Special items (barrel finds; exact behaviour UNKNOWN beyond vanilla): potions, golden apples, cobwebs, TNT, creeper eggs, anvils, scaffolding, ender pearls, snowballs (knockback only), fishing rods. GUESS: vanilla behaviour everywhere; TNT lit on placement (vanilla needs flint; use block-place -> primed TNT, 4 s fuse); creeper egg spawns a creeper; anvil is a placed falling block. No enchanting tables, furnaces or crafting (Skymart replaced crafting, W1 remix).
- Candy Land only: water-column elevators, buckets disabled (R-SB1 notes). Not needed for a generic build.

## 5. Border
CONFIRMED (W1, R-SB1, R-SB2): circular border shrinks from the sides AND from top and bottom (ceiling and floor); on-screen text "Border closing" (sides), "Border raising" (floor), "Border lowering" (ceiling); red plate banner "BORDER SHRINKING!"; standing outside it damages you; first banner seen at ~03:30 left (MCC AZ, Forest Hill 03:29); 01:00 left banner also seen; in overtime no border; MCC 4KO made damage ticks faster and more consistent. Supercompressor uses all three types (first map to).
UNKNOWN: radii, speeds, damage amount, tick rate, vertical limits, per-map timetable. Proposed timetable (GUESS, 240 s round, scaled to our map radius R and height H):
| Time left | Event |
|---|---|
| 4:00-3:30 | border static at map edge |
| 3:30 | "BORDER SHRINKING!"; walls close from R to 0.45R over 120 s |
| 1:30 | ceiling lowers / floor raises toward the centre height band over 60 s ("Border lowering/raising") |
| 0:30 | walls to 0.15R |
| 0:00 | overtime: all borders removed |
Damage outside: GUESS 1 heart per 0.5 s (fast, consistent per MCC 4KO), ignoring armour. Void: instant death.

## 6. Combat / rules
- Friendly fire: off (teams of 4; engine already off). Source: R-SB2/ENG; GUESS-consistent with MCC.
- Fall damage: ON in void-bottom maps; Coral map has solid ground bottom (R-SB1). Feather Falling in boots confirms fall damage matters (W1). CONFIRMED indirectly.
- Hunger/regen: UNKNOWN. GUESS: hunger locked full, vanilla natural regen on (golden apples and health potions exist, so regen is not infinite-heal).
- Kill credit: kill feed prints "[+N] X was slain by Y", "was blown up by", "fell out of the world", "didn't want to live in the same world as" (R-SB1 frames). Credit last damager for void: UNKNOWN window; keep engine's 10 s.
- Death: elimination, no respawn; spectate (can shop); inventory drop vs grave UNKNOWN. GUESS no drops needed (gold lost with the player; wallet stays for team purchase).
- Blocks: infinite placement; breaking own placed blocks allowed; map blocks breakable except gold/diamond nodes give currency (W1). Map-edit protection of structure: UNKNOWN GUESS breakable. Build height: limited by the ceiling border (W1).
- "Aces" tracked: one player killing all four of a team (W1).
- 1 diamond per elimination (W1).

## 7. Coins (current MCC 30 table, CONFIRMED W1 + COINS)
- 2 per other player who dies while you are alive.
- 40 per personal elimination.
- 50 for surviving the round, split among the surviving winners of the winning team.
- Team bonus by order the whole team was eliminated: 1st(last standing) 65, 2nd 55, 3rd 46, 4th 37, 5th 29, 6th 22, 7th 16, 8th 12, 9th 8, 10th 5 (team pools; COINS divides by 4 per member).
- Eras: MCC 9: 2 / 50 kill / 50 survive, no team bonus. MCC 29: 2 / 30 kill / 50 survive, team 135,110,90,70,55,40,30,20,15,10. MCC 30+: current. Applies per round, 3 rounds, event multiplier applied by core.
- Record: 1,323 unmultiplied coins in one game via 25 kills at MCC MU (W1 trivia; sanity check, 25x40=1000 plus extras).

## 8. HUD
Sidebar (R-SB1/R-SB2 frames): `MCC: <EVENT> [n/8]: SKY BATTLE` / `MAP: <NAME>` / `ROUNDS (r/3)` with pips / `PLAYERS REMAINING: x/40` / `GAME COINS (x1.0):` top-4 teams / `LIVE SCORES: MCC.LIVE`.
Top: round timer MM:SS centre; pre-round "STARTING ROUND IN: 00:14"; border banner plate; top-left team heads with health bars + "Teams Alive 10/10"; top-right kills (sword) and deaths (skull). Above hotbar: gold and diamond counts. Centre text: "DOUBLE ELIMINATION", "Border closing/raising/lowering", "You Died". Chat: kill feed and "N PLAYERS REMAIN!" milestones (R-SB1). Sounds: UNKNOWN (use the core's existing elimination/countdown sounds).

## 9. Gap table: our SkyBlockle engine vs real Sky Battle (ranked for tonight)
| # | Gap | Engine today | Smallest change | Tag |
|---|---|---|---|---|
| 1 | Round structure | 1 round of 1080 s, countdown 10, grace 0 | game-seconds 240, rounds 3 (loop round start/reset, keep teams), overtime flag | W1 |
| 2 | Win/end | last side alive or timeout tiebreak | at 0:00 with 2+ sides: overtime, remove border, play until one side left | W1 |
| 3 | Coins | 70 / 10 / 150 | kill 40, survive-death 2, alive-at-end 50 split over winners, team placement table 65..5 by elimination order | W1/COINS |
| 4 | Start kit | empty, grave drop | give wooden sword, leather legs+boots, iron pick Eff III, team-concrete blocks refilled to 64 | W1 |
| 5 | Chests/loot | friend's loot islands via SbLoot | swap tables for barrel tables in sec.3; team-share on open | W1 + GUESS |
| 6 | Skymart shop + gold/diamond nodes | none | GUI with section 4 prices; gold/diamond ore break hooks; +1 diamond per kill; hats | W1 |
| 7 | Border | wall only, 18-min points | 240 s schedule, add ceiling/floor axes + banners, none in OT | W1 + GUESS |
| 8 | HUD | boss bar/sidebar custom | rename lines per sec.8, add ROUNDS and PLAYERS REMAINING x/N | frames |
| 9 | Graves | enabled | disable (grave:false, drop-items false) | GUESS |
| 10 | Map | friend's skyblock islands | placing an MCC-style spawn-pod ring + barrels is a map task, outside this spec | - |

Minimum viable for tonight: items 1-4, 7 (walls only), 8, 9; then 3 team bonus and 6 if time.

## 10. Confirmed vs unknown summary
Confirmed: 3 rounds, 4 min, overtime without border, 10x4 teams, infinite blocks, border shrinks from sides/top (and floor), gold/diamond values, Skymart prices and hats, team-wide upgrades, dead players shop, coin table, barrels shared to team, kill diamond.
Unknown (guess flagged): exact start food/hotbar, loot counts and frequencies, barrel counts, border radii/speeds/damage, hunger/regen, grace, overtime cap, sounds, shop UI.

## Permission and credit

**Noxcrew (Minecraft Championship) publicly allowed the recreation of this Blizzard Sky Battle map.**
The Blizzard map is an official MCC Sky Battle map (built by Noxcrew for the Minecraft Championship). Noxcrew's
public statement allows existing recreations of it, and this project is exactly that: an existing recreation of
the Blizzard Sky Battle map, built from the reference material in this research pack.

- Credit the map to **Noxcrew / Minecraft Championship** wherever the map is shown, named or shipped.
- Keep this note with the files, the research pack and the built plugin (`game-plugins/SkyBattleMcc`,
  `game-plugins/SkyBattle`), so the permission travels with the work.
- The reference images and frames in this pack remain third-party material from MCC broadcasts and the MCC wiki.
