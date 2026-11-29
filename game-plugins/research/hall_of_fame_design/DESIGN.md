# Hall of Fame - design proposal (design only, nothing built)

Replaces the west leaderboard wall on the lobby plaza with an MCC-style Hall of Fame: individual top 10 on the left, team standings on the right (our addition, 1 to 10 teams).
Nothing was built, no code or config was edited, no server was touched, nothing was committed. All images are schematic voxel renders made by `tools/*.py` (my own raycaster, not Minecraft textures).

## Images, in viewing order

| # | File | What it shows |
|---|------|---------------|
| 1 | `01_site_plan.png` | Plaza overview + zoom: footprint, what it replaces, door, bypasses, spawn sight line |
| 2 | `02_exterior_A.png`, `02_exterior_B.png`, `02_exterior_C.png` | Front elevation (orthographic) + 3/4 view from the spawn side, with block dimensions |
| 3 | `03_interior_floor_plan.png` | Floor plan, entrance in the middle, slots numbered, sightline cone from the door |
| 4 | `04_teams_T1.png`, `04_teams_T2.png`, `04_teams_T3.png` | Team wing options, each with 8 teams and 10 teams (cutaway) |
| 4b | `04b_teams_topdown_plans.png` | The same 3 options x 2 counts, top-down |
| 5 | `05_interior_doorway_T1_8teams.png`, `05_interior_doorway_T2_10teams.png` | Eye level from the doorway, both wings |
| 5b | `05b_interior_players_wing.png` | Players wing cutaway, ranks 1-10 |

Conventions: local frame `u` = depth into the hall (0 = front wall, 17 = back wall), `v` = sideways (+v = LEFT as you enter), `h` = height above the floor block (floor block is h=0, you stand at h=1).
World mapping: `x = -20 - u` (block) / `x = -19 - u` (continuous), `z = 80 + v`, `y = 70 + h`. The door faces east (+x) toward the plaza, so "left wing" is the south half (+z).
Label sizes in the renders assume a text display line is about 0.25 blocks tall at scale 1.0. That is an assumption to verify in game.

## 1. What I found in the code (read-only)

- **The lobby is generator output, not a recreation.** `HubManager.build()` runs `new HubGenerator(vox, SEED).generate()` and records a `v<N>` marker (`HubGenerator.VERSION = 8`). Only the Decision Dome drum comes from `HubRecreation`. So the plaza can be changed by editing `HubPlaza` and bumping `VERSION` (which makes `HubManager` clear and rebuild the hub), or by pasting just this region.
- **Plaza:** centre (0, 80), radius 40, paving y=70 (you stand at y=71). Hedge ring r 37.4-40 with openings at 270+/-34 (gate), 90, 0, 180, 45, 135 degrees. Emblem mosaic 27x27 in the middle, rings to r 16.5, brick field to r 33.5, gold ring r 34.
- **Spawn:** (0, 71, 108) yaw 180 (facing north, toward the gate and the Decision Dome). The rainbow arch is at (0, 140), so the "rainbow road" is the south path (`HubSights.paths`, 5 wide sand strip) and the spawn view has the old wall on the left.
- **Old leaderboard** (`HubPlaza.leaderboard()`): wall plane x=-32, three thick (x -34..-32), z 70..90, 13 high with a crest to y=94, pilasters at z=69 and z=91, light bar at x=-31, reserved x -34..-31 / z 69..91. Text display at (-30.8, 77.5, 80.5) yaw -90 plus a label at y=83.7. The wall faces +x (east), so the new door also faces east: the same side the wall faces now.
- **Existing axis:** a flush gold/sea-lantern runner already runs along z=80 from x=-29 to x=-17 ("West -> leaderboard"). The new door sits on that line.
- **Things in the way:** planters at k=3 and k=4 (about (-24, 70) and (-24, 90)), lamp posts at 157.5/172.5/187.5/202.5 degrees (r=36), the hedge arc, and the west path to the aquarium, which starts at (-40, 80) and is currently only reachable by walking round the end of the wall.
- **Not in the way:** team booths (east), gate towers and approach (north, z < 45), spawn runner (south), mascot at (-50, 100), the dome.
- **Hub text:** `HubManager.spawnDisplays()` makes one `TextDisplay` board from `leaderboardLines` (`MinecraftMondayPlugin.hubBoardLines()`: online count, team size, mode, then TEAM STANDINGS by `scoring.getTeamPoints`). `refreshDisplays()` runs every 40 ticks. Team count comes from `scoring.getActiveTeams()` (1..10), already wired as `HubManager.activeTeams` / `padActive(i)`.
- Plaza sign text (`HubPlaza.build()`) says "LEADERBOARD"; it should become "HALL OF FAME".

### Footprint chosen
**x -37..-20, z 62..98 = 18 deep x 37 wide**, door 5 wide at z 78..82 on the x=-20 face, forecourt carpet x -19..-17 (the ring is at r 16.5, so the door is about 1.5 blocks from the ring). The same shell is used by all three facades so the interior plan is valid for each.

Impact list (needs your OK, see questions):
1. Removes the old wall, crest, light bar, 2 planters, 4 lamp posts and about 40 blocks of hedge. The back corners reach r about 41, a little past the hedge ring. The terrain is flattened to r about 46 (`HubGenerator.flatten`), so this should be on flat ground; verify in game.
2. The west hedge opening (180 degrees) ends up behind the building. Proposed: add an opening at about 214 degrees (z about 58) and start the aquarium path there (`OPENINGS` and the first points of the west path in `HubSights.paths`). The existing 135 degree opening already gives a south-west bypass. The old wall also blocked the straight route, so this is not a regression, only a tidy-up.
3. The plaza sign and the `HubManager` leaderboard board change.

## 2. Interior (shared by every option)

Shell 37 x 18 x 12 clear height (ceiling slab h=13, roof deck h=14), floor flush with the plaza (no steps at the door). Back wall: cyan glass between quartz pillars so the statues read against the sky (as in `mcc20_0458`). Ceiling: black/white concrete checker with gold stripes and sea lanterns (`mcc20_0458`). Floor: andesite/dark grey checker, a 3-wide rainbow strip (team colours, same order as the gate banners) from the door to the Your Placement pillar (`mcc20_0458`'s rainbow strip). Block count of the bare shell about 2,850.

### Left wing: individual top 10 (all options)
A 3-tier riser, rank 1 highest at the back nearest the aisle and descending outward and forward (the MCC rule from `mcc20_0458` / `dd_0156`: rank 1 highest at the back, 4+ lower).

| Tier | Blocks (u x v) | Top above floor | Ranks | Statue centres (world x, y, z) |
|------|----------------|-----------------|-------|--------------------------------|
| Back plinths, cream `smooth_sandstone` + quartz top + gold edge + medal on the front face | 4 x 4 each, u 13..16, v 4..15 | +5 / +4 / +3 | 1, 2, 3 | (-33.5, 76, 86), (-33.5, 75, 90), (-33.5, 74, 94) |
| Middle tier, u 10..12, v 5..12 | 3 x 8 | +2 | 4-7 | (-30.5, 73, 86/88/90/92) |
| Front tier, u 7..9, v 4..9 | 3 x 6 | +1 | 8-10 | (-27.5, 72, 85/87/89) |

Why three tiers instead of MCC's single long platform: from the doorway the default FOV (70 vertical = about 102 degrees horizontal at 16:9) only shows about 1.2 blocks sideways per block of depth. Ten statues in one row at 2-block spacing cannot all be on screen from the door in a 16-deep room. The staggered tiers keep all ten inside the cone (worst case rank 10 at 47 degrees) and nobody hides anybody (see `03_interior_floor_plan.png`). Cost: it is less like MCC's long line. If you prefer the long line, ranks 8-10 need a head turn.

Labels: three lines per statue (rank ordinal / coins + coin icon / name in team colour), as in `mcc20_0458` and `dd_0156`. Scale 1.7 for 1st, 1.4 for 2nd-3rd, 1.1 for 4th-10th. Names over about 10 characters are tight at 2-block spacing; the middle and front tiers are already staggered, and long names can be shrunk to scale 0.9.

### Your Placement (optional)
A 1x1 quartz pillar with a yellow cap on the door axis at (-34.5, 74, 80.5) (u 15, v 0), straight ahead from the door (`mcc20_0504`), gold floor ring around it. Label "YOUR PLACEMENT / rank / coins / name". Only the viewer sees their own statue (technique below). Players with 0 coins or staff see "Unranked" or nothing.

### Right wing: team standings
Three options below. All start rank 1 nearest the aisle, mirroring the players wing, and trim themselves to the active team count.

### Sightline results (door at the eye position, default FOV)
- Players wing: all 10 within the cone.
- T1: identical geometry, all readable. T2: board spans 20-41 degrees off axis, about 16 percent foreshortened, readable. T3: ranks 6/8/9/10 are at 51/58/53/63 degrees, so they need a head turn.

## 3. Exteriors

All three: red/white/teal + gold + orange door, crown motif, from `downloads/images/wiki__HallOfFame.png`.

### A - Compact hall (`02_exterior_A.png`)
- **What:** low wings with a red fascia carrying the lettering across the whole frontage: HALL (left wing) | OF (crown pylon) | FAME (right wing). Small crown pylon, canopy porch over the red-carpet forecourt.
- **Footprint:** 37 x 18 + a canopy 4 deep (u -5..-2, world x -18..-15, v -5..5). The canopy front reaches x=-15, which is over the black ring of the emblem (r 15-16.5); trim it to 2 deep if you want the ring clear. Heights: parapet 16, pylon 22. Front adds about 1,030 blocks.
- **Palette:** `cyan_concrete` base, cyan stained glass, `quartz_block` pillars every 5, `red_concrete` fascia, `white_concrete` 3x5 letters, `yellow_concrete` OF, `gold_block` trim and crown, `orange_concrete` door frame, `red_wool` carpet.
- **Reference:** the red/white/teal colours, orange door and crown of `wiki__HallOfFame.png` in a low-rise form. Not a copy of the layout.
- **Implementation:** pure block build inside `HubPlaza`, using the existing `Draw`, `Glyphs`/pixel-font helpers, `HubVenue.emblem` for the crown if wanted. Optional TextDisplay "HALL OF FAME" is not needed because the block lettering is enough.
- **Effort:** low. About 1 builder-day including interior shell.

### B - Wide hall, full lettering (`02_exterior_B.png`)
- **What:** glass storey the full width (you see the podiums from outside), tall red panel with stacked block letters HALL / OF / FAME (5x5, 23 wide, OF in yellow) as on the MCC building, crown on top, teal wing tops with crown banners.
- **Footprint:** 37 x 18, panel relief 3 deep (world x -37..-17). Glass storey 12, panel to 34, crown to 41 high. Front adds about 2,550 blocks.
- **Palette:** `white_concrete` frame/letters, `red_concrete` panel, `cyan_concrete` wing tops, glass, `quartz_block` mullions, `gold_block` crown/trim, `orange_concrete` door.
- **Reference:** `wiki__HallOfFame.png` (stacked letters on a red panel with crown), `wiki__TheChamps.png` (crown banners, gold).
- **Implementation:** same as A, bigger. Pixel-font letters come from `put_word` style loops (see `tools/engine.py` G5 glyphs). Height 41 is taller than anything on the plaza except the gate towers; can be scaled down by using 4x5 letters (panel to about 30).
- **Effort:** medium. About 2 builder-days.

### C - Open pavilion (`02_exterior_C.png`, optional)
- **What:** colonnade (6 quartz columns, 9-wide centre opening), gold beam, red lettered band (A-style lettering) with a crown above. No front wall and no door, so both podiums are readable from the forecourt: fewest steps to see standings.
- **Footprint:** same 37 x 18 shell, front adds about 810 blocks. Heights: band 15-20, crown 27.
- **Palette:** `quartz_block` columns, `white_concrete` beam, `gold_block` trim, `red_concrete` band, white/yellow letters.
- **Reference:** `wiki__TheChamps.png` and `frames/s4_1m09_champs_stage_team_build.jpg` (gold, red, crown).
- **Implementation:** as A. Open front means it is exposed to weather-style mobs, falling etc.; nothing hostile spawns in the lobby, so fine. A velvet rope of gold blocks (shown) discourages wandering on the plinths from the outside.
- **Effort:** low. About 0.75 builder-day.

## 4. Team standings options (right wing)

Common handling of the team count N (1..10): ranks come from `scoring.getTeamPoints` sorted descending (ties by registered size, as `hubBoardLines()` does), N from `scoring.getActiveTeams()`. Slots beyond N are not built at all (platform ends in a gold cap post / rows are omitted / columns are omitted). N=1 shows only the plinth for 1st; N=2,3 only the raised steps. When N changes (Admin Tools), re-run the small trim routine (about 30 fills).

### T1 - Banner podium (`04_teams_T1.png`)
- **What:** same riser as the players. Ranks 1-3 on 4x4 plinths (+5/+4/+3) with a 4 wide x 5 tall team-colour banner hung on the back wall (white crown icon, gold top bar), a team-colour crest block on the plinth and a medal on the plinth face; ranks 4-7 and 8-10 get a 1x3 team-colour flag on the +2 and +1 tiers. Floating label per rank: ordinal, coins + coin icon, team name.
- **Footprint:** 14 wide x 16 deep (v -4..-17, u 1..16). 8 teams: 3 plinths + 4 + 1 flags; 10 teams: 3 + 4 + 3. About 350-370 blocks.
- **Palette:** `smooth_sandstone` plinths, quartz top, gold trim, team `*_wool` banners and `*_concrete` crests, gold/silver/bronze medal blocks.
- **Reference:** `dd_0156` (3-step cream podium, medals, 4th+ lower), `mcc11_0124` (gold/white/orange plinths).
- **Implementation:** plinths and flags are real blocks (rebuilt only when rank order changes; recolour by swapping materials per slot). Banners as blocks (cheap, no entity) or `ItemDisplay`/`BlockDisplay` for a smooth recolour. Labels: `TextDisplay`. Team icon: coloured ■ glyph or a pack glyph (see open questions).
- **Sightlines:** every slot within the cone.
- **Effort:** medium, about 1.25 builder-days plus 0.5 day for the live recolouring code.

### T2 - Wall board, sidebar style (`04_teams_T2.png`)
- **What:** a gold-framed black board on the back wall (12 wide, height `ceil(0.75*N + 3.2)` = 10 for 8 teams, 11 for 10). Title "TEAM STANDINGS", then rows `1. [icon] Name ........ 11880 [coin]` in the style of the sidebar in `dd_0138`. A leader-colour emblem is inlaid in the floor in front.
- **Footprint:** 12 wide x 1 deep on the wall, plus the emblem 5x5 on the floor. About 170 blocks.
- **Palette:** `black_concrete` panel, `polished_blackstone` inner border, `gold_block` frame, quartz/teal wall.
- **Reference:** `dd_0138_dome_sidebar_team_standings.jpg`.
- **Implementation:** one `TextDisplay` per row (so rows can be coloured, animated and swapped independently) or a single multi-line one like the existing board; background colour as the current board does. Row count follows N. Cheapest and the easiest to read from the door (board is the only option whose whole content is on screen from the doorway).
- **Effort:** low, about 0.5 builder-day. It is also the safe first step: build it first, upgrade to T1 later.

### T3 - Pillars that scale with coins (`04_teams_T3.png`)
- **What:** 2x2 team-colour pillars with gold caps on a shared 1-block plinth, heights `1 + round(8 * coins/maxCoins)` (1 to 9 blocks), two staggered rows (back = odd ranks, front = even ranks), a label over each cap. Shows the gaps between scores at a glance.
- **Footprint:** 14 wide x 8 deep (v -4..-17, u 7..14); 4 columns for 8 teams, 5 for 10. About 440-500 blocks.
- **Palette:** team `*_concrete`, `gold_block` caps, cream/quartz plinth.
- **Reference:** none direct (our addition); borrows the Champs gold pedestals (`wiki__TheChamps.png`).
- **Implementation:** pillars as stacked blocks (collision, simple) or `BlockDisplay` with an animated Y scale (`setTransformation` + `setInterpolationDuration`, smooth growth). Needs a barrier ring if displays are used.
- **Sightlines:** ranks 6, 8, 9, 10 are 51-63 degrees off the door axis. Tall front pillars also hide part of the row behind. Weakest for readability; strongest as a toy.
- **Effort:** medium, about 1 builder-day.

## 5. Implementation notes (Paper 1.21.1, named only)

- **Build:** replace `HubPlaza.leaderboard()` with a `hallOfFame()` method; extend `HubLayout` with `hofPlayerSlots[10]`, `hofTeamSlots[10]`, `hofPlacement` (x, y, z, yaw) and board anchors; bump `HubGenerator.VERSION` (full hub rebuild by `HubManager`) or add a region paste. Statue yaw is -90 (facing east, toward the door), same as the old board.
- **Statues, option S1 (no dependency):** `ArmorStand` with a player head (`PLAYER_HEAD` + `SkullMeta#setPlayerProfile` / `PlayerProfile` with the textures property), dyed leather chestplate/leggings/boots in the team colour, `setArms(true)`, `setBasePlate(false)`, `setGravity(false)`, pose angles for an arms-down stance. Crown for ranks 1-3: an `ItemDisplay` with a gold-crown pack model (the repo already ships a resource pack via `PackServer`) or a scaled gold helmet as a fallback. Head-only skins, body is the team colour.
- **Statues, option S2 (full skin like MCC):** fake player entities sent by packets (PacketEvents or ProtocolLib shaded, or NMS) with the player's signed skin (`Player#getPlayerProfile().getProperties()` for online players, `Bukkit.createProfile(uuid).update()` async and cached for offline ones). Per-viewer visibility is free with packets. It adds a dependency and a skin cache; I recommend it as an upgrade, not as the first cut.
- **Statues, option S3 (cheap bust):** `ItemDisplay` of a player head at scale 3-4 on the plinth.
- **Labels:** `TextDisplay` (as `HubManager.text()` already does): billboard CENTER or VERTICAL, `setBackgroundColor`, `setLineWidth`, scale through `Transformation`, `setViewRange` about 0.5 to avoid loading all at once, `setSeeThrough(false)`. Colours via `McmFx.text(...)` like the current board. Coin icon: Unicode or a pack glyph.
- **Per-player Your Placement:** spawn one statue (+ label) per online player at the pillar with `Entity#setVisibleByDefault(false)`, then `Player#showEntity(plugin, entity)` for the owner only (Paper API). Remove on quit; `setPersistent(false)`. Alternative: a single viewer-targeted packet entity if S2 is chosen.
- **Refreshing from live scores:** reuse the 40-tick `refreshDisplays()` loop; build a snapshot (`scoring.getPlayerPoints(uuid)` over registered players, `scoring.getTeamPoints(name)`, `scoring.getActiveTeams()`), hash it, and only touch entities when the hash changes. Push an immediate refresh from the coin-award path (`CoinFeedback`) and at game end so the reveal is not 2 seconds late. For rank swaps, change the head item / label text rather than teleporting. Pillars/banners: `Transformation` interpolation about 20-40 ticks.
- **Entity housekeeping:** reuse the existing tag + `removeTagged()` pattern so reloads do not duplicate displays.
- **Data caveat:** `getPlayerPoints` is per registered player; whether it persists across events (lifetime vs current event) is a rules question (see below).

## 6. Rough effort (builder-days, one person; code days separate)

| Piece | Build | Code |
|-------|-------|------|
| Shell + interior dressing (shared) | 1.0 | 0.5 (generator hook, layout fields) |
| Facade A / B / C | 0.5 / 1.5 / 0.5 | - |
| Players riser + labels + S1 statues | 0.5 | 1.0 |
| T1 podium / T2 board / T3 pillars | 1.25 / 0.5 / 1.0 | 0.75 / 0.5 / 1.0 |
| Your Placement | 0.1 | 0.5 |
| Hedge/path/plaza sign tidy-up | 0.25 | 0.25 |
| S2 packet statues (upgrade) | - | 1.5 to 2 |

## 7. Recommended combination

**Facade B + the shared shell + players riser (S1 statues) + T1 banner podium + Your Placement, delivered in phases:**
1. Shell, facade B, old wall removed, T2 board as a stopgap (rows from `getTeamPoints`) so the standings are live early.
2. Players riser with S1 statues and labels.
3. Replace the board with the T1 podium (mirror of the players wing, trims to 1-10 teams).
4. Your Placement.
5. Optional: S2 full-skin statues; crown/medal polish.

Why: B is the most recognisable MCC silhouette and reads from the spawn (40 blocks away; its letters are 5 blocks tall) and from the rainbow road; the glass storey means the podiums are visible before entering. T1 reads as a pair with the players wing and degrades cleanly for 1..10 teams. T2 is the cheap fallback; T3 is the least readable. C is the best if "barely walk" matters most and you accept an open front.

## 8. Questions for you

1. **Footprint:** OK to remove the old wall, 2 planters, 4 lamp posts and about 40 blocks of hedge, and to add a hedge opening at about 214 degrees and re-root the aquarium path? Or should I try a narrower hall (31 wide, 12-wide wings, spacing 1.7)?
2. **Facade:** A, B or C? B is 41 blocks tall; shall I cap it at about 30?
3. **Team wing:** T1, T2 or T3 (or T2 first, T1 later)?
4. **Individual standings basis:** coins this event, or lifetime? Offline players included? Ties by what? What should the board show between events (last event, or live)?
5. **Statues:** armour-stand + head with a team-colour body (no dependency), or full-skin packet statues (adds PacketEvents/ProtocolLib)?
6. **Icons:** is there a coin glyph or team icon glyphs in the resource pack, or should I use Unicode (coloured squares/circles)?
7. **Empty slots:** trim to the active count (proposed) or keep all 10 slots, dimmed?
8. **Rebuild method:** bump `HubGenerator.VERSION` (rebuilds the whole hub and wipes manual edits) or paste only the region? Does the hub have hand edits we must not lose?
9. **Lobby info:** the old board also shows Online / Team size / Mode lines; where should those go (spawn sign, action bar, sidebar)?
10. **Pairs:** MCC Double Date shows best pairs; if team size 2 should the individual wing show duos?
11. **Door:** open doorway (as drawn) or an orange roller door that opens during lobby time?
12. **Plaza sign:** change "LEADERBOARD" to "HALL OF FAME" and swap the arrow positions as needed?
