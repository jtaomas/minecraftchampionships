# Hall of Fame v2 - standings built into the plaza (design only)

Supersedes the building idea in `../DESIGN.md` (v1 is untouched). Nothing was built, no code or config edited, no server touched, nothing committed. Images are schematic voxel renders (my own raycaster, `tools/`), not Minecraft textures. Label sizes assume a text-display line is about 0.25 blocks tall at scale 1.0 (to verify in game).

## Images, in viewing order
1. `01_hub_before_after_site_plan.png` - whole hub before/after: what is removed, what is added
2. `02_plaza_topdown_both_wings.png` - plaza top-down, both wings, both states
3. `03_eye_rainbow_road_both.png` - eye level from the rainbow road, both wings
4. `04_eye_spawn_left_players.png` - eye level from spawn, left wing (Player Rankings)
5. `05_eye_spawn_right_select.png` - right wing, state 1: team selection
6. `06_eye_spawn_right_leaderboard.png` - right wing, state 2: team leaderboard
7. `07_team_leaderboard_closeup_8_and_10.png` - close-up, 8 and 10 teams
8. `08_player_riser_closeup.png` - close-up of the riser and sign
9. `09_team_wing_state_switch.png` - how the right wing switches and how heights update
10. `10_freed_space_options.png` - the two options for the freed space and what each removal frees

## What I identified in the code
- **Team-select area:** `HubPlaza.teamPads()`. 10 pads (3x3, sea-lantern centre, team-colour cross, gold corners) on an arc r=29.5, angles -49.5 to +49.5 degrees every 11 (east side), with a framed 3-wide, 6-high booth behind each at r=32.8. `HubManager` puts a `TextDisplay` over each pad (`teamDisplays`, "STEP TO JOIN"), runs particle rings, and only pads with index < `scoring.getActiveTeams()` are active (`padActive`). Joining goes through `joinTeamFromPad`. Booth colours follow `Draw.TEAM_DYES`.
- **Old leaderboard wall:** `HubPlaza.leaderboard()` (x -34..-31, z 69..91, plus crest). Removed in v2.
- **Aquarium:** `HubSights.aquarium(-92, 56)`: base drum R16 (+3 rim), glass dome about 18 high, flatten pad r20 at y=69.
- **Volcano:** `HubSights.volcano(118, 26)`: R=34, H=46 (summit y=115), lava streaks, crater. Its east path (`paths()`) ends there.
- **The "bloxy thing":** `HubPlaza.mascot()`, "Original mascot Bloxy": a cube-headed showman statue (red jacket, blue trousers, gold star in a raised hand) on an 11x11 pedestal at (PX-50, PZ+20) = (-50, 100), label "BLOXY the MCC mascot". It is not the Crown Cube (east terrace) or the Champions' Cup (west terrace); those stay.

## 1. The plaza itself (unchanged)
Ring, emblem, r16.5 black/ochre ring, brick field, gold ring r33.5-34.5, hedge ring, lamp posts, planters, gate, spawn runner and flush runners are untouched (`02_plaza_topdown_both_wings.png`). Everything new reuses the plaza palette (cream/quartz, gold, `polished_blackstone`, `stone_bricks`, sea lantern) and follows the ring's curve, built in polar coordinates around (0.5, 80.5).

## 2. Left wing: Player Rankings (replaces the old wall)
Arc riser centred on the west spoke (180 degrees), on the brick field between r 21 and r 33.5 (it never touches the black ring or the gold ring). The two west planters (157.5 and 202.5 degrees) stay.

| Tier | Radial band | Top above floor | Ranks | Tiles |
|------|-------------|-----------------|-------|-------|
| Back plinths (cream + quartz top, gold front edge, gold/silver/bronze medal on the face) | r 29.5-33.5 | +4 (2nd, left/south), +5 (1st, centre), +3 (3rd, right/north) | 1-3 | 5 wide x 4 deep each, 5.5 blocks apart |
| Middle tier | r 25-28 | +2 | 4, 5, 6, 7 left to right | 4.2 wide each |
| Front tier | r 21-24 | +1 | 8, 9, 10 left to right | 5 wide each |

- **Statues:** one per slot at the slot centre, facing the plaza centre; crowns on 1-3. Labels (3 lines: ordinal / coins + coin icon / name in team colour): scale about 3.0 for 1st, 2.5 for 2nd-3rd, 2.0 for the rest at plaza viewing distances (20-40 blocks).
- **Your Placement:** 1x1 quartz pillar with a yellow cap on a 3x3 gold plate at polar (r 27.5, 146 degrees), the south end of the wing, which is the first thing you pass from the spawn. Statue + label visible only to the viewer.
- **Sign:** gantry on the hedge line, posts outside the ring (x=-38, z=63 and z=98, r about 42), red board with gold border z 62..99, y 86..99, `white_concrete` 3x5 letters "PLAYER" (23 wide) over "RANKINGS" (31 wide), gold crown on top, faces east. It stands over the hedge and cuts nothing out of it.
- **Block cost:** about 400 riser blocks + about 600 sign blocks + pedestal. Plaza sign text becomes "< PLAYER RANKINGS | ^ DECISION DOME | TEAMS >".

## 3. Right wing: TEAMS (two states)
The same 10 booth slots on the east arc (r 32.8). Viewer standing inside the ring facing east: left = north end (angle -49.5), right = south end.

### State 1 - before the tournament (`05_eye_spawn_right_select.png`)
Exactly as today: pads, booths, "STEP TO JOIN" labels, inactive teams greyed. Only addition: the TEAMS sign (cyan board, 5x5 `white_concrete` letters, 29 wide, y 92..105, posts at x=38, z=64/96, outside the ring, crown on top).

### State 2 - tournament running (`06_...`, `07_...`)
- One column per active team, ranked by coins: rank 1 at the left (north end) and the shortest at the right (south end). Column 3x3 on the booth footprint, team colour, gold cap with a sea-lantern core; rank 1 gets a gold crown; label above: ordinal / coins + icon / team name (scale about 3.2 for 1st, 2.6 others).
- **Height:** `h = 3 + round(12 * coins / leaderCoins)` blocks (3 to 15). Leader always 15, a team on 0 coins is 3. A relative scale means the chart always uses the full height; use an absolute scale if you prefer to see the gap grow over the event.
- **Count handling (1 to 10):** ranks occupy slots centred on the arc (`start = (10 - N) / 2`); the other slots show a dark pad plate and nothing else. 8 teams: slots 2-9; 10 teams: all slots; 1 team: slot 5 only. The pads stay as plates (no joining during the tournament, to be confirmed).
- **Sign** stays "TEAMS" in both states; a small text display under it reads "LIVE STANDINGS" in state 2 and "STEP ONTO A PAD TO JOIN" in state 1.

### How it switches (`09_team_wing_state_switch.png`)
Driver: the existing lobby/championship flag (`championshipMode` in `MinecraftMondayPlugin`, `HubManager.intermission`). Three techniques compared:
- **A - rebuild blocks:** about 1,500 block updates per refresh, no animation; good only for a static frame.
- **B - displays on a fixed frame (recommended):** the generator builds a neutral frame once (10 gold/dark base plates, invisible barrier sleeves 3x3x15 per slot so nobody walks through a column, the signs). A `BlockDisplay` shaft + cap and a `TextDisplay` label per slot do all the colouring. State 1 = shaft is booth-height 4 and shows the team's colour/glass; state 2 = shaft is retargeted to the rank's team and height. Switching is a transform + colour + text change; the transition is about 3 seconds of tween.
- **C - swap entity sets:** two pre-spawned sets hidden/shown. Instant, but double the entities and no morph.

**Height updates when standings change:** a dirty flag (coin award, join/leave, admin change) plus a 20-tick refresh (and an immediate one at game end) computes the sorted list and N from `scoring.getActiveTeams()`, and diffs against the last snapshot. A slot whose team changed gets a recolour and label crossfade (a swap between two slots glides with `teleportDuration`); a slot whose height changed tweens `Transformation.scale.y` over 40 ticks with `interpolationDuration`; rank 1's crown display follows slot 1. Displays beyond `viewRange` cost nothing. In-hub players see columns rise and swap live.

## 4. Techniques, shared with v1
- **Statues:** S1 armour stand with player head and team-coloured leather armour (no dependency), or S2 packet-based fake players with the full skin (adds a dependency). **Labels:** `TextDisplay` as `HubManager.text()` does, billboard CENTER. **Your Placement:** spawn one statue per online player with `setVisibleByDefault(false)`, then `Player#showEntity(plugin, entity)` for the owner only. **Refresh:** reuse the 40-tick `refreshDisplays()` with a snapshot hash plus event pushes. Details in `../DESIGN.md` section 5.
- **Generator:** replace `HubPlaza.leaderboard()` with `playerRiser()` + two `gantry()` calls, add `HubLayout` fields for slot anchors (player slots, team slots, Your Placement), neutral booth recolour hook, and `HubManager` spawns the displays. Bumping `HubGenerator.VERSION` rebuilds the hub; or paste only the plaza arcs.

## 5. Lobby clean-up and the freed space (`01_...`, `10_...`)
| Removed | Frees (approx.) | Notes |
|---------|-----------------|-------|
| Aquarium (-92,56) | disc r20 = about 1,250 blocks of flat ground at y=69; about 8,600 blocks of dome airspace; the glass/prismarine shell is about 2k blocks | centre 95 blocks from the plaza centre; west path and the shrine path pass it |
| Volcano (118,26) | about 3,600 blocks of ground, about 42,000 blocks of rock, 46 high | centre 130 blocks from the plaza centre; the east path ends there; restore natural hills |
| Bloxy mascot (-50,100) | 11x11 pedestal + figure about 24 high, about 1,500 blocks | about 14 blocks outside the plaza ring; best as lawn/trees |

**Option 1 - Games Rotunda (map miniatures):** on the old aquarium pad: a round plaza r22 with 16 plinths (10 outer 6x6, 6 inner 4.5x4.5), each a miniature of one game's map with a label, in a ring around an MCC emblem, linked by a 5-wide Boulevard of Games from the plaza's west hedge opening. 16 slots cover: Ace Race, TGTTOS, Race, BattleBox, BuildMart, Clouds 2, Dodgebolt, Find the Button, Foot Race, Grid Runners, Hunger Games, Rocket Spleef, Sands of Time, Space Race, Yeti Set Go, Parkour Warrior (the `mcc_*` worlds; the owner picks the final playlist).
Technique: an offline tool samples each map's region files (top block colour per cell, 1:16 to 1:32, vertical exaggeration about 1:8) and writes a small voxel schematic; the generator pastes them on plinths; a `TextDisplay` label per plinth; optional `Interaction` entity click for a description; the current/next game's plinth glows (light block or highlight display). Alternative lite version: item-frame maps from the existing 700-image reference pack, no sampler.
**Option 2 - Parkland:** pond + cherry grove on the aquarium pad, lookout deck on the shrine path, picnic lawn and trees where Bloxy stood; no entities, no upkeep.

Volcano: restore to natural terrain in both options. Paths: the east volcano path is cut back to the hedge opening; the west path keeps its plaza opening and ends at the rotunda or lookout.

## 6. Rough effort (builder-days, code separate)
| Piece | Build | Code |
|-------|-------|------|
| Left riser + sign + Your Placement | 1.0 | 1.5 (statues, labels, per-viewer, refresh) |
| Right wing: neutral frame, barrier sleeves, TEAMS sign | 0.75 | 0.5 |
| Right wing: displays, state switch, tweening | - | 1.5 |
| Remove wall, aquarium, volcano, Bloxy, re-root paths | 0.75 | 0.25 |
| Option 1 rotunda + sampler tool + 16 miniatures | 2.0 | 1.5 |
| Option 2 parkland | 0.75 | - |
| S2 full-skin statues (upgrade) | - | 1.5-2 |

## 7. Questions
1. Siting: OK to build both signs just outside the hedge (posts at r about 42) over the existing hedge ring, and to reuse the 10 booth slots for the columns?
2. Left/right: the leaderboard orders tallest-left as seen from inside the ring facing east. From the spawn that reads far to near. Is that the intended view, or should it be left to right as seen from the spawn?
3. Column heights relative to the leader (always full height) or absolute (grows through the event)? Cap at 15 blocks?
4. After the tournament starts, are teams locked (pads become plates), or can players still change team?
5. Between tournaments or after a reset: go back to team select, or stay on the last standings for a while?
6. Individual standings: this event's coins or lifetime? Offline players? Ties?
7. Statues: armour stand + head (team-colour body) or full-skin packet statues?
8. Freed space: Option 1 (Games Rotunda) or Option 2 (parkland)? If Option 1: all 16 maps, or only the playlist? Static miniatures or glowing "now playing"?
9. Do you want a smaller version of the map gallery closer to the plaza (the Bloxy pocket) instead of the aquarium pad, accepting a smaller (about 7 plinth) gallery?
10. OK to delete the volcano/aquarium/mascot, which means regenerating (generator version bump) rather than hand-editing?
