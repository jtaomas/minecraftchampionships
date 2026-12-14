# The real MCC Decision Dome vs ours (research, 2026-12-15)

Research only: no world, plugin, config or build was changed. Reference frames are in `frames/` (third-party footage, gitignored, local only); `raw/` holds the source clip (delete when done). Frames are cited as `[NN]`.

Sources: MC Championship Fall Stars central stream (youtube.com/watch?v=MNWINwO9KrU, 2026-09-05; frames 01-07, 21-29e), Philza POV of the same event (cMcZ74IhcrI; 08-13), Haunted Hoedown admin POV (RNsB714EU7M; 14-16), mcchampionship.wiki.gg/wiki/Decision_Dome (rules, power-up catalogue; stills 17-20), and the earlier local packs `research/decision_dome_vod/NOTES.md`, `research/dome/mechanics_vote/`, `research/existing_maps/decision_dome_recreation/`.

Confidence: H = seen clearly or stated by the wiki; M = seen once / estimated; L = inferred. Standard layout described: Season 6 (2026).

## 0. The owner's memory, checked

| Memory | Verdict | Reality |
|---|---|---|
| Each of the 8 games on its own raised platform | Partly wrong | The 8 games are 8 sectors of one square central dial (~20 blocks, rounded corners) at the bottom of a deep pit, split by black dividers [04][27]. The raised sections around it are the 10 team pods: stepped team-glass terraces where players stand [01][26]. |
| A big textured sign above each game | Right (it's a cube) | A ~3-block game cube per sector, hung from a white cross gantry: gold lid frame, game-colour checker, pixel-art icon and the name on all four sides [29b][29d][05][02][23]. Custom pack art; hidden/removed games show a dark cube with a gold `?` [23]. Season 1 had big hanging banner boxes [19]. |
| Shoot eggs at the section | Close | One chicken egg in slot 1, thrown with a normal right-click arc from the pod [10][08]. |
| A chicken drops in; that's the vote | Right, with one rule | The egg hatches one chicken where it lands; it wanders and counts for the sector it stands in when the glass dividers rise [04][15][16]. |

## 1. Layout

- **Arena shell:** grey stone-brick walls, NPC fan balconies in team colours, drapes with mascot faces, lanterns, white ring round the pit rim. Bright, even light. (H)
- **Pit:** ~45-50 across (M), grey stepped andesite/stone walls. (H)
- **10 team pods:** each a stack of 3-4 hollow square trays (team concrete rim, stained-glass floor/front) stepping down toward the dial; open-topped, so players look straight down on it. Rainbow order red → pink. (H) Dunked teams drop into the pit frozen in ice [09].
- **Dial:** square, chamfered corners, ~19-21 across (M), stepped black rim; white striped floor (likely wool, M); 4 straight 1-block black dividers plus 4 stair-step diagonals meeting at an orange/magma centre. Sectors are red before the vote and turn white as each game is revealed [23]→[24]→[27]. One sector is green in every 2026 frame (meaning unknown). At close, 2-high lime glass-pane fences with black posts rise on every divider [15][16][12]. (H)
- **Cross gantry:** white 2×2 beams ~8-10 above the dial, copper centre; each arm drops L-brackets ending in lantern-panel blocks; two cubes per arm, eight total. (H form, M size)
- **Coin Modifier boards:** two, on opposite arms, angled at the pods: black frame, red face, gold `COIN MODIFIER` and `▸ ×1.0 ◂`. ~10×4-5. [23][03]
- **Crown:** gold, ~13-15 wide, 8 red-tipped points, hung high above the gantry on one thin pole/chain; static. [26][07]
- **Cube anatomy:** ~3×3×3 (M); gold lids top and bottom overhanging ~⅛ block with orange inset border, corner studs and a centre notch per edge; four identical sides: game-colour checker (~4×4 cells), big icon in the top two-thirds, white bold name with dark outline below (long names stack, e.g. `BINGO` + small `BUT FAST`); full-bright (M). [29b][29d][29e][05]
- **Arrival:** facade with `CHAMPIONSHIP` sign, block clock, `To the Decision Dome!`, gold ring door, red carpet [21]. View from the pod rail looks down on the dial; cubes and boards sit near eye level of the upper trays [08].

## 2. Vote, step by step

1. `DECISION DOME IN` → `PREPARING VOTING` (~60 s). Tutorial box bottom left: welcome; "you'll receive a chicken egg... throw it into the sector of the game that you wish to vote for"; "keep an eye on your inventory for special equipment..."; "Now, let's reveal the available games!" [22][02][23]
2. **Roll call**, one game at a time: chat `[Decision Dome] <Game>!`, a hologram with icon and name over the dial, the cube flips `?` → art, its sector floor turns red → white [24][25][07].
3. From Game 2: chat "Every team is receiving Decision Dome items based on their overall placement!", then a full-screen `COIN MULTIPLIER ×N` title with spinning coins [11].
4. `VOTING BEGINS IN` (3-13 s): title `Get ready to vote!`, yellow `Vote!` hologram over the pod opening [10].
5. `VOTING CLOSES IN: 00:30`: right-click throws the egg; each egg hatches exactly one chicken; chickens wander; no counts shown; power-ups live.
6. `GAME CHOSEN IN` (8-13 s): fences rise at once with a quiet glass sound [15]→[16]; power-ups still work [14]; chat `Counting votes...` then `And the chosen game is...`.
7. **Tally:** chicken +1, frog −1, mega chicken +3, mega frog −3, by sector occupied; plurality; a tie prints "Vote tied! Picking a game from the ones voted for." and picks uniformly among the leaders.
8. `TELEPORTING IN` (8-9 s): big white game name with yellow `Teleporting soon...` [06][29]; chat `[Decision Dome] <Game>!`; orchestral swell (`decision_dome.game_selected`); yellow world text `<Game>` / `N votes` over every live sector [05][29c]. No fireworks, spin or crown motion.
9. **After:** hard cut to the game. The played game's cube goes back to `?` and its sector no longer counts; the dial is topped up (`New Game Added!`, usually at Game 6); with one game left there is no vote ("Confirmation Dome").

### 2.1 Power-ups (wiki, Season 6)

Given per team, scaled by event placement; none in Game 1 or Game 5 (audience vote); not carried over; a dunked team loses the rest.

- **Spells:** Glacia (freeze a mob), Levitas (levitate a sector), Mitosis (copy a mob), Petrification, Sticking (sticky sector), Transmutation (chicken ↔ frog), Vampirism (bat for 3 s), Waning/Waxing (size −/+), Infernus (sector on fire), Swapping (swap places with a dial mob [12]), Ultra Glacia (freeze a sector), Ultra Waxing.
- **Curses (target a pod):** Entrapment (cage), Featherweight (levitate 10 s), Infestation (spiders/cobwebs), Jack (pumpkin heads), Shrinking, Supporting (give them your merch), Amphibia (team and its chickens become frogs), Dropshot (throw through the pod ceiling), Dunking [09], Invasion, Discombobulation (swap pods and skins), Freezing (eggs become Frozen Chicken Eggs).
- **Relics:** Magic Mirror (reflect curses), Coin of Fate (3 uses, 50/50 double eggs or dunk yourself), Spellcheck (stop spells/curses 10 s), Swinging Watch (hypnotise all mobs 10 s).
- **Eggs:** Frog Egg (−1), Mega Chicken (+3), Mega Frog Egg (−3).
- **Inactive/older, still seen:** Chicken Swap, Crossbow [14], Cupid's Bow, Dunk, Fire Bomb, Fox Launcher, Mega Chicken Swap, Paint Bucket, Ultra Adhesive, UNO Reverse Card.
- **Dome modifiers:** Frog Dome (all votes negative), Dunk Bonanza, Scrambled Eggs (infinite eggs + crossbows), seasonal extras, Audience Blockout.
- There is no "golden chicken"; the frog is real and is −1.

## 3. Versions

- Season 1: flat 4-colour dial, big hanging textured banner boxes, stacked ring pods [19].
- Season 2: all-red dial, black `?` cubes with gold lids, coin multiplier sign [18].
- Season 3 to now (still in Fall Stars / Haunted Hoedown 2026): pit, stepped glass pods, white 8-sector dial, cross gantry with 8 hanging cubes, 2 Coin Modifier boards, suspended crown [17][01][26]. **Use this one.** A 6-game variant has 6 wider sectors [20].

## 4. Cube designs seen (Fall Stars Game 1)

Composition reference only: do not trace or ship MCC textures.

| Game | Face colour | Icon | Frames |
|---|---|---|---|
| Build Mart | teal-green | silver shopping cart | [29b][29d] |
| Battle Box | orange | green leather chestplate | [29d] |
| Ace Race | green | purple winged sneaker | [03][27] |
| Sky Battle | sky blue | hot-air balloon | [29b] |
| Survival Games | red | diamond sword | [29][05] |
| Bingo but Fast | royal blue | bread/waffle | [25][05] |
| Hole in the Wall | purple | green wall piece | [29e] (M) |
| Parkour Warrior | teal | green lizard-like figure | [29e] (M) |
| Others | Meltdown orange-red, Railroad Rush yellow train, TGTTOS brown chicken, Grid Runners magenta grid, Sands of Time magenta hourglass | | [14][17] |
| Hidden/removed | dark checker, gold `?` | | [23] |

## 5. Ours today

- **Mechanics, largely faithful:** one egg → one chicken, sector at tally is the vote, plurality, uniform ties, signed votes, dividers rise at close, hidden counts, removal and refill, Confirmation Dome, 12 power-ups with MCC rarity weights (phase 2 — Levitas, Infernus, Petrification, Transmutation, Cage, Freezing, Dunking — off).
- **Room:** `HubVenue` v6 pastes the fan "Decision Dome - Recreation": 10 solid 5×5, 51-tall team towers between players and dial (dial 0-18 of 25 points visible from the walk ring); crown on the towers [30][31].
- **Signs:** per sector a `TextDisplay` name plus a vanilla-item `ItemDisplay` 2.4 blocks over the wedge (`HubDialView.prepare`, `DomeArena.iconFor`). No cubes, gantry, art, Coin Modifier boards, `?` state or roll call.
- **Reveal:** gold ★ title and 3 s of fireworks (`DomeSession.fireworkTick`).
- **Live config:** voting 35 s, settle 3 s (real 30 s / 8-13 s) — owner settings (`# owner 2026-12-07`), flagged only.
- Chickens are `setAware(false)` visuals on a logical walk, so they look less alive than vanilla wandering.

## 6. Gaps, ranked by visual impact

1. No game cubes / art over the sectors [29b][23].
2. No cross gantry and no Coin Modifier boards [02][23].
3. Pods are solid towers hiding the dial instead of open stepped terraces over a pit [01][26].
4. Round dial, all labels at once, instead of a square white dial with a red → white roll call [23][24][27].
5. Crown sits on towers instead of hanging high above the gantry [26].
6. Reveal: gold title + fireworks instead of white name, yellow `Teleporting soon...`, yellow per-sector counts.
7. Missing pre-vote beats: tutorial box, `COIN MULTIPLIER` title, `Get ready to vote!`, `Vote!` hologram [22][11][10].
8. Settle 3 s vs 8-13 s (owner setting).
9. 12 power-ups vs 32; pod curses off.
10. Arena dressing: keep our own Nocturne drum.

## 7. Build proposal (needs owner approval before any build)

### 7.1 Geometry (inside the Nocturne drum, r ≤ 45)

| Element | Target | Blocks |
|---|---|---|
| Pit | r 24, 26 deep, walls step 1 per 2 of radius | andesite, stone bricks, polished andesite |
| Rim ring | r 24-28, walkable | white concrete, calcite |
| Pods ×10 | 4 hollow trays (7×7 outer, 5×5 glass), each 2 lower and 1.5 nearer than the one above; centred r ≈ 16-21, 36° apart; entry from the rim; no roof; 1-high glass rail | team concrete, team stained glass |
| Dial | 21×21, 3-block chamfers, top 12 below the lowest tray, 2-high stepped rim | black concrete / polished blackstone |
| Dial floor | white live / red hidden, repainted at runtime like `setWedge` | white / red wool |
| Dividers | straight N/E/S/W lines, 2-step stair diagonals, magma or orange glazed terracotta centre | black concrete |
| Divider fence | 2-high panes, post every 2nd block (already implemented) | lime stained glass pane, blackstone wall |
| Cross gantry | 2×2 beams, arm 9, 10 above the dial, two L-brackets per arm (drop 3) with lantern-panel ends | white concrete / smooth quartz, froglight or sea lantern |
| Cube anchors ×8 | centre 5.5 above floor, r ≈ 6.5 on each sector bisector | — |
| Coin Modifier boards ×2 | E/W arm ends, tilted 20° to the pods, face 10×5 | — |
| Crown | ours, or a 15-wide gold crown with red tips, hung 8 above the gantry on a chain/pole | gold, yellow/red concrete, spruce |
| Lighting | light blocks level 15; displays at brightness 15 | `light` |

### 7.2 Cube signs: resource-pack model on an ItemDisplay (recommended)

- One `ItemDisplay` per cube: scale 3, brightness 15, face swapped at runtime with `setItemStack` (hidden `?` → art → removed `?`). Our pack is already `pack_format 34` with custom item models.
- Rejected: map art (flat, 288 persistent map IDs), block pixel art (too coarse — the current rudimentary look), banners.
- **Pack** (generator in `resourcepack/src`, never hand-edit `pack/`): `mcmshow:item/dome/cube_<game>.json`, a 16³ cube with `cube_<game>_side` on the sides and `cube_lid` top/bottom, plus two lid-frame elements `[-1,14,-1]→[17,16,17]` and `[-1,0,-1]→[17,2,17]` textured `cube_lid_rim`; `cube_hidden.json`; registered via `custom_model_data` on `paper` (and the 1.21.4 `items/paper.json`, like `egg.json`); constants in `McmGlyphs`. Side texture 96×96: game-colour checker (24 px cells), our own icon in the top 60 px (our 16×16 `font/game/game_*.png` ×3 or redrawn at 48×48), name in our logo pixel font with a 2 px outline in the bottom 30 px. Lids 32×32 gold. Board: 320×160 red/gold plane; `×N` as texture variants or a `TextDisplay` in the HUD font.
- **Plugin** (`HubDialView` / `FallbackDialView`): replace the per-wedge TextDisplay + vanilla item with one cube display per wedge (FIXED, facing in, starting hidden); a roll call during `OPENING` every 2.5-3 s (swap model, repaint red → white, chat line, 2 s hologram, chime); reveal in white with yellow `Teleporting soon...` and yellow per-sector `<Game>` / `N votes`, no fireworks; played game's cube back to `?`; show the next slot's coin multiplier on both boards and as a pre-vote title.

### 7.3 Order of work

1. Pack: cubes, hidden cube, board; preview sheet.
2. Cube displays + gantry + boards on the existing dial (quick win, no world rebuild).
3. Roll call, reveal restyle, multiplier display.
4. Interior rebuild (pit, stepped pods, square dial, hung crown), replacing the fan recreation — owner approval required.
5. Optional: settle 8-13 s; phase-2 curses once pods are open.

### 7.4 Conflict with `LOBBY_DOME_BRIEF.md`

That brief forbids replicating MCC's layout; the owner now wants MCC's. Suggested split: recreate the layout and mechanics, keep our own art and brand (icons, lettering, Block Showdown colours, our crown; no MCC logos or textures).

## 8. Open questions

1. The single green sector on the 2026 dial.
2. Cube scale (3 vs 4) and hang height.
3. Hole in the Wall and Parkour Warrior icons partly hidden (M).
4. Dial floor block (wool or other).
5. Tie reveal visuals not captured in 2026 footage.

## 9. Frame index (`frames/`)

01 overview (pit, pods, dial, crown) · 02 gantry from above · 03 cube close-up + Coin Modifier · 04 dividers up, chickens penned · 05 reveal counts + big cubes · 06 reveal title · 07 crown + roll-call hologram · 08 pod POV · 09 dunked team in the pit · 10 `Vote!` hologram, egg in hotbar · 11 `COIN MULTIPLIER` title · 12 player inside a wedge · 13 reveal from POV · 14 Haunted Hoedown cubes + power-up chat · 15/16 divider before/after · 17 wiki current layout · 18 Season 2 · 19 Season 1 banners · 20 6-game dial · 21 facade · 22 welcome tutorial · 23 all `?` cubes, red dial, board · 24 sectors turning white · 25 Bingo cube flipping · 26 wide room · 27 best top-down of the dial · 28 settle · 29 reveal with cubes · 29b/29c cube close-ups and counts · 29d face detail · 29e lid detail · 30/31 our current interior.
