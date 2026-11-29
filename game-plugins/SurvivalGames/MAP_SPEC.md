# Survival Games map spec (40 players, 10 teams of 4)

Design spec for fitting any candidate Survival Games map to our MCC-style game (Paper 1.21.1, `hungergames`). Written before any downloaded map was looked at. Writing and research only: no code, config, map or world was changed.

**Tags.** Every number is tagged **[MCC source]** (stated or shown by MCC material in the research archive), **[measured estimate]** (measured or derived from MCC frames and renders, or computed) or **[our design choice]** (our decision, with the reasoning next to it).

**Evidence used.** `AUDIT.md` (sections 2, 3, 5, 6); `research/mcc_archive/survival_games/` sg-1 and sg-2 `notes.md` and `STATUS.md`; the wiki page `source_hunt/src-3/_verify/Survival_Games.wikitext`; `VISUAL_REFS.md`; MCC frames `sg-2/frames/015935`, `020800`, `020840`, `024310`, `025105`, `025115`; the audit comparison images in `previews/audit/`; the working-tree `config.yml`, `TeamPads.java`, `SurvivalGamesGame.java` and `ImportedSgLoader.java`; `plugins/McmSurvivalGames/config.yml` (read only). The research is private and git-ignored. No MCC image is copied into this repo; the three diagrams here are original drawings.

---

## 0. Summary table

| # | Item | Value | Tag |
|---|---|---|---|
| **Playable area** | | | |
| 1 | Players / teams | 40 = 10 teams x 4 | [MCC source] (wiki, sg-2 s1, "10 Teams of 4" overlay) |
| 2 | Border shape | **Square** (the vanilla world border cannot be a circle) | [MCC source] (red curtain frames) + engine fact |
| 3 | Start border | **256 x 256** (half-width 128). Accepted window 224-288 across | [our design choice], bracketed by [MCC source] "~200-400 across" (VISUAL_REFS) |
| 4 | Stage 1 / 2 | half-width **84** at 5:00 (45 s shrink), **52** at 7:15 (40 s shrink) | [our design choice]; timings match the working-tree config |
| 5 | Last Stand border | **52 x 52** (half-width 26), final shrink 8:55-9:25 | [measured estimate] MCC final area ~45-60 across |
| 6 | Game clock | 15 s countdown, 25 s grace, 11:00 clock, **OVERTIME!** until one team is left | [MCC source] |
| 7 | Source footprint accepted | usable land >= 192 across (extend if < 224), crop if > 288 | [our design choice] |
| 8 | Build height | walkable ground y 40-120, ground relief 12-40, structures <= y 200 | [our design choice] |
| **Density (40 players)** | | | |
| 9 | Land area / per player | ~57,700 m2 land (88 % of 65,536) = **~1,440 m2 per player**, 5,770 per team | [our design choice] |
| 10 | Chests, total | **~180** (140-220) incl. 12 centre (revised from ~310: the 133 stat does not support it, see 2.2) | [our design choice], looting-throughput reasoning; MCC count itself unknown |
| 11 | Chests per 1,000 m2 of land | **3.2** (2.5-3.8); 2.7 on gross area | [our design choice] |
| 12 | Max loot-free gap | every land point **<= 30** blocks from a chest (hard 34); 95 % <= 16; mean <= 8 | [our design choice], Poisson maths |
| 13 | First encounter | first PvP contact 0-40 s after grace; first kill 60-120 s after grace | [measured estimate], low confidence |
| **Chests** | | | |
| 14 | Tiers | centre 12 (4 %), rich ~25 (8 %), normal ~275 (88 %) | centre/outer split [MCC source] (wiki P21); shares [our design choice] |
| 15 | Placement shares (non-centre) | interior 45 % / open 30 % / roof-upper 13 % / hidden 12 % | [our design choice] |
| 16 | Chest spacing | >= 6 apart on a floor; <= 5 chests in any 12-block radius | [our design choice] |
| 17 | Spawn exclusion | no chest within 10 of a pad centre; 4-9 chests within 25 of every pad | [our design choice] |
| 18 | Balance | quadrants 25 % +/- 4; 64 x 64 cells 3.5-7.5 per 1,000 m2 | [our design choice] |
| **Centre** | | | |
| 19 | Mound | radius 7 (14 across), 3-6 high, 12 centre chests, tall landmark >= 28 | [measured estimate] MCC mound 10-12 across; [MCC source] "single tall landmark" |
| 20 | Last Stand vs spawn | LS box (half 26) contains the mound but **no pad**; pad edges >= 2 outside it | [our design choice] |
| **Spawns** | | | |
| 21 | Pads | 10 pads, 5 x 5, 2 x 2 slots 2 apart, ring radius **40** (36-42), 36 deg apart | MCC ring r~15-22 [measured estimate]; ours [our design choice] |
| 22 | Pad spacing | 24.7 between centres, 19.7 between edges; <= 3 of the other 9 pads in line of sight | [our design choice] |
| 23 | Pad fairness | equal radius +/- 1.5; walk to the mound within +/- 10 %; height within +/- 4 | [our design choice] |
| **Coin crates** | | | |
| 24 | Crates | **4 per game**, coins only; at +0:40, +2:30, +6:00, +7:30 after grace | count [MCC source]; times [our design choice] |
| 25 | Zones | one crate per quadrant; band shrinks with the border (see 6.2); landing 9 x 9 flat, open to sky | [our design choice] |
| **Cover / look** | | | |
| 26 | Longest sightline | **<= 72** hard, p95 <= 48, median <= 24 | [our design choice]; MCC forest 20-40 [measured estimate] |
| 27 | Cover | prop every <= 10 blocks; >= 65 % of land within 4 of cover; no empty circle > 16 radius | [our design choice] |
| 28 | Height | buildings 10-40, ridges 15-30, ground stdev >= 4 | [MCC source] (VISUAL_REFS, sg-2 s7 est.) |
| 29 | Palette | one ground family >= 50 %; saturated accents <= 15 %; red/gold reserved for border, pads, crates | [MCC source] sg-2 s10 |
| 30 | Landmarks | >= 2 per quadrant (>= 20 tall) + 1 centre tower | [our design choice] |
| **Technical** | | | |
| 31 | Format | Anvil `.mca`, upgraded to 1.21.1 data version, relit, no missing chunk in border + 24 skirt | [our design choice] |
| 32 | Removed | command blocks, structure/jigsaw blocks, spawners, redstone, hoppers, signs with click events, all mobs | [our design choice] |
| 33 | Budgets | <= 420 chunks, <= 700 block entities, <= 64 decorative entities, 0 mobs, <= 30 MB region data | [our design choice] |
| 34 | Metadata | `map.yml` v2 (section 9.5), loader-compatible with today's keys | [our design choice] |

---

## 1. Playable area

### 1.1 Border shape: square, 256 across

- **Square, not circle.** The vanilla world border is an axis-aligned square, and the MCC frames show flat red curtain planes (`sg-2/frames/025115`, `020840`). A circular footprint would leave dead corners that the border damages but players still try to reach. The current procedural maps are circles drawn inside a square border; the corners are void. Candidate maps are rectangles, so a square window is the natural fit. [MCC source + engine fact]
- **Size: 256 x 256.** [our design choice], bracketed by:
  - MCC maps are "~200-400 blocks across" (`VISUAL_REFS.md`, medium-high confidence). [MCC source]
  - Our working tree starts at half-width 124 (248 across), and the three procedural maps are 248. 256 is a chunk-aligned round-up (16 chunks) so a map's edges land on chunk borders. [our design choice]
  - Area per player and chest count (section 2) work out for 256; a 300 x 300 start would give 2,250 m2 per player, which pushes contact times beyond what an 11-minute game with a first shrink at 5:00 can fix.
- **Allowed final size: 224-288 across**, in 16-block steps. Nominal 256. [our design choice]

### 1.2 Stages (square half-widths) and the 11:00 game plus overtime

The game clock starts when grace ends. The working-tree config already has the timings (`wait 300 / shrink 45`, `wait 90 / shrink 40`, `wait 60 / shrink 30`, Last Stand at the end of the final shrink, overtime at 0:00 with two or more teams alive). The spec supplies the stage **radii** as absolute half-widths per map instead of percentages.

| Stage | Clock (after grace) | HUD pill | Half-width | Across | Area | Rate |
|---|---|---|---|---|---|---|
| Start | 0:00-5:00 | NEXT SHRINK (30 s chat warning at 4:30) | 128 | 256 | 65,536 | - |
| Shrink 1 | 5:00-5:45 | SHRINKING | 128 to **84** | 168 | 28,224 (43 %) | 0.98 b/s |
| Hold 1 | 5:45-7:15 | NEXT SHRINK | 84 | 168 | 28,224 | - |
| Shrink 2 | 7:15-7:55 | SHRINKING | 84 to **52** | 104 | 10,816 (16.5 %) | 0.80 b/s |
| Hold 2 | 7:55-8:55 | NEXT SHRINK | 52 | 104 | 10,816 | - |
| Final shrink | 8:55-9:25 | FINAL SHRINK | 52 to **26** | 52 | 2,704 (4.1 %) | 0.87 b/s |
| **Last Stand** | 9:25-11:00 | LAST STAND (-0.5 heart per 3 s, floor 1 heart; all players at 1 heart by about 10:19) | 26 | 52 | 2,704 | - |
| **Overtime** | 11:00 onward | OVERTIME! | 26 | 52 | 2,704 | until one team is left |

Evidence and reasoning:

- Staged shrink with `NEXT SHRINK`, `SHRINKING`, `FINAL SHRINK`, and a 30 s chat warning. [MCC source] (sg-2 s1-3)
- First shrink about 5 min in (`NEXT SHRINK 01:21` at 4:28, `00:55` at 4:48 in the MCC 31 clip). [MCC source] (sg-1 s1, observed)
- Later `NEXT SHRINK` values from 01:20 down to 00:02, i.e. holds of 20-90 s. [MCC source] (sg-2 s2)
- Stage radii: [our design choice]. Ratios are 0.656 / 0.406 / 0.203 of the start. Rules for the numbers:
  - Shrink speed at or below 1 b/s, which is below walking speed (4.3 b/s), so a player at the old edge needs about 11 s to get in.
  - **Stage 2 must enclose the pad ring plus 8 blocks** (pad outer edge 42.5 + 8 = 50.5 <= 52), so no team spawns in a zone that dies at 7:15.
  - Stage 1 (168 across) keeps about 43 % of the area, so the outer band (59 % of chests) is looted for 5 minutes before it closes.
- **Working-tree mismatch (needs the engineering agent).** The working tree uses `radius-percent: 60 / 35 / 0` of 124 (74 / 43 / 20). With the spec radii the percentages are 66 / 41 / 20 of 128. The map file therefore carries absolute stage radii (section 9.5) and `last-stand-radius` becomes 26.
- **Last Stand size 52 across.** [measured estimate] The Copper Forest overhead (`020840`, LAST STAND 01:37, 15/40) shows a pocket about 10 pad-widths across, and the Dappled Farm overhead (`025115`) about 12. With a 4-5 block pad that is 45-60 across. MCC says only "a larger space than one block" (wiki History MCC 25). Ours (52) is the middle of the estimate.
- **Alive counts at Last Stand.** About 19/40 at `LAST STAND 02:17`, 15/40 at `01:37` (Copper Crown, frame `020800`, `020840`) and 14/40 at `00:38` (Dappled Farm, `025115`). So about 20 players at the start of Last Stand. [MCC source] 52 x 52 with 20 alive gives about 135 m2 per player. 44 across would be 97 m2 per player, which is why it is not 44. Note that the Copper Crown game is 12 minutes (its overlay), so its timeline is not ours.

![timeline](spec/spec_border_timeline.png)

### 1.3 Hard limits for a candidate map and how to fit it

Definitions: **usable footprint** L = side of the largest square window that contains >= 85 % land and no void or unfinished edge (the validator finds it). The final border side is S.

| Case | Rule | Action |
|---|---|---|
| L < 192 | **Reject** | Too small. 40 players on < 36,900 m2 gives under 800 m2 each and no room for a pad ring of r=40 plus a Last Stand of 52 and its cover. |
| 192 <= L < 224 | Accept with extension | Build an extension strip of (224 - L) / 2 <= 16 blocks per side (continuing the biome, with chests and cover at the same density). S = 224. |
| 224 <= L <= 288 | Accept | S = L rounded down to a multiple of 16; use 256 when L is 248-271. |
| L > 288 | Crop | Choose a 256-288 window. The window must contain the best centre site (section 4), >= 6 landmarks, and keep the shortest-edge ground continuous. Everything outside the border stays only as a scenery skirt (section 8.3). |
| Non-square source | Crop the long axis, extend the short axis, never scale | A source rectangle 400 x 220 becomes a 256 window along the long axis plus 18 blocks of extension per side on the short axis. |

- **Never resample or scale.** A Minecraft map cannot be scaled without breaking every build. "Scale" means crop or extend only. [our design choice]
- **Extension budget:** at most 15 % of the final area may be newly built. Beyond that, reject.
- **Water:** at most 12 % of the final area (20 % if the map ships boats with `boat: true`).
- **Centre alignment:** the mound centre must be within 8 blocks (Chebyshev) of the border centre. The border centre, mound centre, pad ring and Last Stand centre are one point.

### 1.4 Build height and vertical space

[our design choice] throughout, to keep falls, arrow ranges and the 1.21 height window sane.

| Item | Limit |
|---|---|
| World window | 1.21.1 default, y -64 to 320. Map content must sit in y 1-200 (the loader defaults `min_y` 1, `max_y` 200). |
| Walkable ground (open-air and floors of buildings) | y 40-120. Reference ground level (median of ground heights) y 64-96; shift the whole map with a WorldEdit move if it is outside. |
| Ground relief (p95 minus p5 of ground heights) | 12-40 target; hard maximum 70. Stdev of ground height >= 4. |
| Tallest structure | <= 40 above local ground for buildings, <= 60 for at most two landmark towers (must be climbable by ladder or stairs). |
| Headroom | >= 3 free blocks above every walkable surface; >= 4 over pads (CLEAR_HEIGHT in `TeamPads`); >= 10 open sky over crate sites. |
| Void | No column inside the border without a solid block. Falling out of the map is a fail. |
| Fall hazards | No unavoidable drop > 12 blocks on the pad-to-mound route (fall damage over 6 hearts is a spawn-camping advantage). |
| Depth | Solid ground (or water over solid) for >= 3 blocks below every walkable surface. |

---

## 2. Density targets for 40 players

### 2.1 Area per player

| | Value | Basis |
|---|---|---|
| Gross area | 65,536 m2 | 256 x 256 |
| Land (88 % target, 85-92 %) | ~57,700 m2 | water, void and unusable cliffs excluded |
| **Per player** | **~1,440 m2** (gross 1,640) | land / 40 |
| Per team | ~5,770 m2 | land / 10 |
| Stage 1 box (5:45) | 28,224 gross (43 % of start) | from the stage table |
| Last Stand box | 2,704 m2, 135 m2 per player at 20 alive | [MCC source] alive counts |

Cross-checks. The old procedural maps were circles of r=124: 48,300 m2 for 24 to 32 players, 1,500 to 2,000 m2 per player, so area per player is about unchanged. What was wrong was chests (3-10x too low, AUDIT #5), cover and layout, not the size. [measured estimate]

### 2.2 Chest count and density

**What the 133 stat is, and is not (checked 2026-11-29).** The only source is a commented-out line in the MCC wiki's Survival Games infobox, under the label "MCC Live Hall of Fame": `SG_chests_looted = Quig (133)` (saved copy: `research/mcc_archive/source_hunt/src-3/_verify/Survival_Games.wikitext`, line 21; same comment block as `most_kills = Sapnap (36)`, `most_wins = fruitberries (5)`, `most_damage_dealt = Sapnap (1418)` and `SG_airdrops_looted = Technoblade (4)`). [MCC source, weak]

- **It is not a single-game number.** Its siblings are cumulative: 5 Survival Games wins and 36 kills cannot happen in one game (other games' map pages on the wiki record per-event kill records of 10-21). So 133 is a cumulative MCC Live total (all tracked events) or at best one event; the wiki does not say which, and the editors commented the block out, so it is unverified. The earlier reading "one player looted 133 chests in one game, so the map has 300+" was wrong.
- **What it implies instead.** If it is a career total over roughly 10-25 tracked games, the leader looted about 5-13 chests per game. Either way it gives **no lower bound on a map's chest count** and no direct measure of density.
- **Not found anywhere:** an official or wiki per-map chest count. No chest total was found for City Living, World of Cars Farm/Forest, Dappled Farm, Copper Forest or Millionaire Mansions 2 (fandom and wiki.gg block automated fetches; a web search found nothing from the wiki, Noxcrew, Reddit or YouTube). Our sg-1/sg-2 notes record only qualitative placement (chests in barns, lofts, shops; double chests on white slabs beside the centre) and no counts. Per-map counts are **unknown**; do not quote any.

**Practical range (design reasoning, not a measurement).**

- A player in an 11-minute game with a first shrink at 5:00 will realistically open 15-30 chests, and a useful kit (armour, sword, bow, food) is complete after about 8-12. A chest every 8-10 s is a fast looter's ceiling.
- MCC maps are buildings in a town or farm slice; at roughly 60-80 lootable buildings on a 256 map and 1-3 chests each, that is about 120-220 chests. This is an estimate from the frames we have (barns, lofts, shops, a few outdoor chests); no frame-by-frame count was made.
- 40 players are 10 teams of 4 at the spec's pad ring, so 4-5 chests per player (about 18 per team) is enough for a full kit, with contention in the centre and the outer ring creating the fights.

**Our target.**

- **~180 chests (140-220)** for the nominal 256 square with 88 % land.
- **3.2 per 1,000 m2 of land** (range 2.5-3.8), which is 2.7 per 1,000 m2 gross.
- Scales linearly with land area: N = 3.2 x land / 1,000, then the +-20 % band. [our design choice]
- Per player: ~4.5 chests per player at 40 players. Still 3-5 times today's server maps (32-65 chests), about 40 % lower than the earlier 310.
- This is a judgement, not a measured MCC number, so chest count is the first thing to tune after a playtest (aim for a full kit 2-3 minutes after grace ends).

| Zone (Chebyshev from centre) | Land (approx.) | Chests (target, range) | Density per 1,000 m2 |
|---|---|---|---|
| Z0 mound (r <= 7) | 150 | **12** (12) | n/a |
| A: Last Stand box, outside the mound (<= 26) | 2,500 | 8 (6-10) | 3.2 |
| B: 26-52 (pad ring; pad exclusions remove ~40 %) | 7,100 | 16 (12-20) | 3.0 on remaining land |
| C: 52-84 | 15,300 | 50 (42-58) | 3.3 |
| D: 84-128 | 32,800 | 94 (80-108) | 2.9 |
| **Total** | **57,700** | **~180** (140-220) | **3.1** |

Zone D is 57 % of the land and about half the chests. That is deliberate: the border kills it first, so its chests only live 5 minutes, and MCC added better outer loot in P21 to make people go out. [MCC source] (wiki History P21)

Knock-on changes: the loot-gap rule in 2.3 was computed for 5.5 per 1,000 m2; at 3.2 a random scatter gives mean about 8.8 and p95 about 17, so keep max 30 but relax mean to <= 10 and p95 to <= 18 (validator C4 updated). Tier counts in 3.1 scale to ~14 rich and ~154 normal. Validator C1 uses the new range. Other prose in this spec that quotes 5.5 per 1,000 m2 (2.3 Poisson example) was not re-derived.

### 2.3 Maximum loot-free gap

- **Rule:** every walkable land point inside the border is within **30 blocks** (straight line, ignoring walls) of a chest; hard fail above 34. **95 % of points within 16**, mean within 8. [our design choice]
- **Why these numbers.** A random (Poisson) scatter of chests at 5.5 per 1,000 m2 gives mean nearest-chest distance 0.5 / sqrt(0.0055) = 6.7 blocks, a 95th percentile of sqrt(ln 20 / (0.0055 x pi)) = 13.2 blocks, and the chance of a point being more than 28 away is e^-13.5 (effectively never). Our maps are placed by hand, so we allow slack: p95 <= 16, mean <= 8, max <= 30. The audit measured that the old maps left whole quadrants empty (AUDIT s5, Woodland Basin: 17 outer chests on ~48,000 m2); the 30-block rule is what outlaws that.
- **Walking time:** 30 blocks is 5.3 s of sprint (5.6 b/s) or 6.9 s of walk (4.3 b/s). A player in the open is never more than about 6 s from loot.

### 2.4 Expected time to the first encounter

[measured estimate], **low confidence**, and given as a design target, not a measured result.

- **Neighbouring teams start 24.7 apart** (ring r=40, 10 pads). Everyone walks to the nearest chest in the 25 s of grace, and there are about 4-9 chests within 25 blocks of each pad, so neighbours converge on shared chests. A crude simulation (10 teams, greedy nearest-chest walking at 5 b/s, 2.5 s per chest, random chest layout at 1-6 per 1,000 m2, 200 runs each) found a neighbouring pair within 15 blocks at the moment grace ended in essentially every run, independent of chest density. The cause is the pad geometry (24.7 apart), not density. The simulation is crude, because real teams avoid fights and look at each other's positions, and it is not used for any threshold.
- **Targets.** First PvP contact (two teams within 24 blocks with line of sight, PvP on) **0-40 s after grace**; first kill **60-120 s after grace**; no kill before grace ends (PvP is off). In MCC frames the kill feed has entries within 1-2 minutes of grace, though no timestamped first kill was captured. [MCC source, weak]
- **Levers that move it, in order of effect:** pad spacing (wider ring, longer contact time); line of sight between pads (section 5); cover density (section 7).

---

## 3. Chest placement rules

### 3.1 Tiers and shares

| Tier | Share | Count at 180 | Where | Loot table |
|---|---|---|---|---|
| **centre** | 4 % | 12 | The mound only. | `CORNUCOPIA` (today's table) |
| **rich** | 8 % | ~14 (10-18) | Hidden and roof chests; "occasional chests containing powerful equipment" (wiki description). >= 70 % beyond Chebyshev 52, >= 2 per quadrant, none within 30 of a pad. | `OUTER` table plus one guaranteed armour piece (loot work; until then, `OUTER`) |
| **normal** | 88 % | ~154 | Everywhere else. | `OUTER` |

- MCC's tiers: [MCC source] "Chests in the outer areas of maps now offer better loot" (wiki History P21), "improved chest placement", and the wiki description "occasional chests containing powerful equipment". The share and the three-tier split are [our design choice]. The code today only has `OUTER` and `CORNUCOPIA` (the tier is decided by distance <= 20); the `rich` tier needs a small loot change, which the engineering agent is already doing. Until then, `rich` chests are filled from `OUTER`.
- **Vanilla chests only** (no barrels, no ender chests). Double chests count as one chest. The game's scan reads `Chest` tile entities, so trapped chests and barrels are ignored. [MCC source] (sg-1 s1: vanilla chests, vanilla GUI)

### 3.2 Placement mix (non-centre chests)

| Category | Share | Rule |
|---|---|---|
| **Interior** (inside a building, roof or ceiling overhead within 12 and walls on >= 2 sides) | 45 % | At most 3 per building at ground level plus 1 per extra floor. Not within 2 of an exterior door. |
| **Open** (outdoors at ground level among props: cars, stalls, hay, camps, crates, fountains) | 30 % | At least 2 blocks of cover within 4 blocks. |
| **Roof / upper** (>= 6 above local ground or on a platform, tower, balcony or ridge) | 13 % | Reachable by stairs, a ladder or a jump chain of <= 3 steps. |
| **Hidden** (cave, cellar, behind leaves, under a bridge, side nook, boat) | 12 % | Visible from at most 3 of 8 compass directions at distance 8. All `rich` chests prefer this category. |

[our design choice]. MCC context: chests in barns, lofts, shops and double-chest stacks next to the cornucopia (sg-1 s1, s2.1), plus roofs (MM2 renders), but placement is not documented. The roof and hidden shares are what make MCC fights vertical (Dappled Farm barn-roof fights, `024835`).

### 3.3 Spacing and exclusion

- Minimum **6 blocks** between any two chests on the same floor; chests on different floors (>= 4 apart vertically) need only 3 horizontally.
- At most **5 chests** within any 12-block radius (outside the mound), so a building with six chests is a fail.
- **No chest within 10 blocks of a pad centre** (about 1.8 s of walk), so a pad is not a loot room. **At least 2 normal chests** lie between 10 and 20 of every pad centre, and 4-9 chests within 25 (section 5.3).
- No chest within 3 blocks of the start border, and none within 6 blocks of the stage-1 or stage-2 edges, so nobody dies to the border while opening a chest.
- Chest on a **contrasting base** (white or light-grey concrete, smooth stone, or a contrasting planks type) so chests read from 10 blocks. [MCC source] The Hermit Takeover spawn had double chests on white concrete slabs (sg-1 s1).

### 3.4 Balance and evenness

- Quadrant counts (axes through the centre, mound excluded): each **25 % +- 4** (21-29 %). Octants 12.5 % +- 4.
- Split the 256 square into **16 cells of 64 x 64**. Each cell has a chest density between **3.5 and 7.5 per 1,000 m2 of its land** and a coefficient of variation across cells <= 0.25.
- Rich chests: >= 2 per quadrant, no cell with more than 4.
- Per-ring densities in 2.2 stay within their range.

---

## 4. The centre (cornucopia) and the Last Stand

### 4.1 Mound

- **Size: radius 7 (14 across), 3-6 blocks high**, a stepped hill, pyramid or plinth. [measured estimate] The MCC mound is about 10-12 across including its pool or ring (Copper Forest: hay pyramid on a pool, hay and pool about 12; Dappled Farm: grey stepped fountain about 10-11, measured against the pad size in frames `015935`, `020840`, `025115`). We take 14 across so 12 chests fit on three levels with 3-block steps.
- **12 centre chests**: 4 at ground level, 4 on a second step (+2), 4 on the top (+4). [our design choice] That is 1.2 chests per team, so the centre is contested but cannot arm every team. Today's code also places 12.
- **A tall landmark** on or next to the mound, >= 28 blocks high, visible above the tree and roof line from >= 80 % of the land. [MCC source] sg-2 s10: "a single tall landmark plus a ring of coloured pads; readable from the air and from eye level" (the Copper Forest tower, the Dappled Farm fountain).
- **Not a flat plaza.** The mound sits on a plateau 3-6 above the pad ring or in a bowl 3-6 below it. At least 30 % of the walkable cells inside the Last Stand box are 3 or more blocks off the pad-ring median height. [our design choice]

### 4.2 Relation to the Last Stand (fix for "same plaza, first and last fight")

What MCC does: the Last Stand pocket is **centred on the mound and contains the spawn pads**. The Copper Forest overhead (`020840`, LAST STAND 01:37) and the Dappled Farm overhead (`025115`) both show the coloured pads still inside the final border, with the mound in the middle. [MCC source / measured estimate] So in MCC the first and the last fights are in the same area, but MCC avoids the "same plaza" problem three ways: pads sit on broken, uneven ground with rocks, trees and pits; the mound is small; the 25 s grace separates the loot rush from PvP, so the first PvP fights happen out at the outer chests.

Our problem (AUDIT s5): one flat plaza holds the 24 pedestals, the 12-chest cornucopia and the whole r20 Last Stand. The spec fixes it like this:

1. **Pads outside the Last Stand box.** Pad ring r=40; every pad edge is at least 2 blocks outside the half-26 box (nominal margin 3.9). Chebyshev distance of the nearest pad edge to the centre must be >= 28. Nobody stands on a team pad in the final fight, and the final fight is not fought at anyone's spawn. [our design choice]
2. **The Last Stand box is its own place.** It holds the mound (plateau or bowl), 8-14 normal chests, >= 6 cover objects of >= 2 height, >= 2 height levels, and >= 4 entries, so the final is a small fortress fight, not a plaza brawl.
3. **Time separation.** The pad-to-mound walk is 40 blocks, 7.1 s sprint (9.3 s walk). The 12 centre chests are gone in the first minute of grace, and the first PvP fights happen at the pad ring and outward (5:00 first shrink). By the time of the Last Stand (9:25) the centre has been empty for about 9 minutes.
4. **Optional.** `last_stand.centre` in `map.yml` may offset the final box from the mound by up to 16 blocks (default 0 = MCC-faithful). It needs the border to tween its centre; leave it at 0 until the engineering supports it. See open question 3.

![template](spec/spec_template_topdown.png)

---

## 5. Spawns

### 5.1 Layout

- **10 pads x 4 slots = 40 spawn blocks.** Pad 5 x 5 blocks (half 2) with a 2 x 2 slot grid 2 blocks apart, facing the centre. This is what `TeamPads` builds today (`cols = ceil(sqrt(4)) = 2`, `half = 2`). MCC pads look about 4-5 blocks across (measured against the mound and the ground steps in `015935`, `020840`), so 5 x 5 is right. [measured estimate]
- **Ring radius 40** (36-42 allowed), pad 0 on the +x axis by default, **36 degrees between pads**, the whole ring may be rotated up to 18 degrees to fit terrain. [our design choice]
- MCC pad distance: the owner's range is "roughly 15-40". The frames give about 15-22 (Copper Forest ring about 29-32 across, pad centres about 9-13 apart; consistent with 10 pads on r~20). [measured estimate] We are at 40 because the Last Stand is square and the pads must clear it: a circle of radius r only clears a square of half-width h on the diagonals when r x cos 45 deg >= h + 2.5 + margin. With h=26 and no pad on a diagonal (the 36-degree ring puts pads at 36 and 54 degrees, not 45), the nearest edge is at 40 cos 36 - 2.5 = 29.9.
- **Working-tree mismatch.** Today's `TeamPads.build(... padMin=24, padMax=min(48, radius-12))` puts the ring at base radius `max(24, ceil(10 x 9 / 2 pi) + 2) = 24`. That is **inside** this spec's Last Stand box (half 26). The engineering needs either `pads:` in `map.yml` (section 9.5) or a config `pad-ring-radius: 40`.
- Pad base: neutral light-grey concrete in the template. The game recolours to the team colour at start (the 10 colours in `TeamPads.concreteFor`).

### 5.2 Spacing and angles

| Quantity | Value | Reason |
|---|---|---|
| Angle between pads | 36 deg | 10 equal pads. |
| Centre-to-centre of neighbours | 24.7 | 2 x 40 x sin 18 deg |
| Edge-to-edge of neighbours | 19.7 | 24.7 - 5 |
| Minimum allowed edge-to-edge (any pair) | >= 14 | [our design choice] MCC is closer (about 8 at r~20), ours is wider. |
| Pad to stage-2 edge | pad outer edge >= 8 inside it (42.5 vs 52: margin 9.5) | The ring must survive the 7:15 shrink. |

### 5.3 Line of sight and fairness

- **Line of sight between pads.** From each pad centre at eye height, an unobstructed ray reaches **at most 3 of the other 9 pads** (neighbours may see each other; the rest of the ring is broken by cover >= 2 high). PvP is off during countdown and grace, so seeing each other costs nothing before 0:25 but affects bows and chases at grace end. [our design choice]
- **Equal distance to the centre.** All pad centres within **+-1.5 blocks** of r=40 (straight line to the mound centre), and the walking path from each slot to the mound edge within **+-10 %** of the median path. [our design choice]
- **Equal access to loot.** For every pad: **4-9** normal or rich chests within 25 blocks of its centre, spread (max minus min <= 3); the nearest non-centre chest 10-20 blocks away for all pads (spread <= 5); at least 2 normal chests between 10 and 20. No pad within 6 of a rich chest.
- **Equal terrain.** Pad heights within +-4 of each other, none steeper than a slope of 1 in 4 on the ground below, no water or lava within 4 blocks of the pad.
- **Assignment.** Pads are given to teams in random order each game, so no team keeps a position. [our design choice]

![pads](spec/spec_pad_layout.png)

---

## 6. Coin crates

### 6.1 How many and when

- **4 per game, coins only** (180 coins pooled to the team). [MCC source] (wiki "Goals", History MCC 18; the working tree already pays coins only)
- **Timing** (after grace ends; drop descent 20 s; break 6 s): [our design choice]; MCC gives no timings, only "Airdrop incoming N blocks from you!" chat lines (sg-2 s5).

| Crate | Announce | Lands | Border at landing | Allowed Chebyshev band (centre = 0) |
|---|---|---|---|---|
| C1 | +0:40 | +1:00 | 128 | 56-116 |
| C2 | +2:30 | +2:50 | 128 | 56-116 |
| C3 | +6:00 | +6:20 | 84 (hold 5:45-7:15) | 30-74 |
| C4 | +7:30 | +7:50 | shrinking to 52 (ends 7:55) | 16-42 |

Why those times: C1 pulls teams outward early (loot rush ends about 1:00); C2 mid-hold in the long 5-minute hold; C3 right after shrink 1 when 28,000 m2 remain; C4 pulls people into the stage-2 box before the final shrink. The break window is done well before the next shrink starts (C3 breaks by 6:30 < 7:15, C4 by 8:00 < 8:55). This agrees with the working tree's scheduler, which spaces four crates between 35 s and `lastStandStart - drop - 4`.

### 6.2 Allowed-zone rule (tied to the border stages)

At announce time T, the crate position P must satisfy all of:

1. **Inside the future border.** `Chebyshev(P) <= H(T + 20 + 6 + 10) - 10`, where `H(t)` is the half-width the border will have (target) at time t (the working tree already does a similar projection: `projectedRadius - 6`). A crate must still be inside the border at landing, during the 6 s break, and with a 10 s margin.
2. **Outside the inner exclusion.** `Chebyshev(P) >= 16` (beyond the mound ring), and **>= 12 from every pad centre** and >= 12 from the mound edge.
3. **One per quadrant.** Four different quadrants over the game (random order); the band for C1 and C2 starts at 56, so the first two crates cannot sit in the centre.
4. **At least 60 blocks** from any other active crate.
5. **From the map's `crate_sites` list** (section 9.5): >= 12 pre-validated sites, **3 per quadrant** (one in each band: 56-116, 30-74, 16-42). If none is valid at announce time (e.g. all fall outside the future border), fall back to the nearest site that passes rule 1, never to a random spot. (The audit found that map crate spots are unused and crates land at random: AUDIT #19.)

### 6.3 Clear landing space

For each `crate_sites` entry:

- **9 x 9 flat** footprint: all ground within +-1 block of the site height (the break range is 4.5).
- Solid non-liquid, non-ice ground. No leaves, foliage, slabs or stairs.
- **Open to the sky**: every column in the 3 x 3 centre has no block above the ground up to y 320, so the descent and the beam are not blocked; the 9 x 9 has >= 6 free blocks of headroom.
- No chest within 4 blocks, not inside a building, no wall taller than 3 within 3 blocks (so the crate cannot be broken from behind a wall by a sniper without exposure, and a team of 4 can stand around it).
- **Beam visibility:** the beam is drawn with force-sent particles to 90 blocks; the site must have a skyline gap, i.e. not be in a canyon narrower than 20 blocks. [our design choice]

---

## 7. Cover, sightlines and verticality

MCC context: dense props at every scale: cars, fences, hay bales, stalls, lamps, signage (AUDIT s5; sg-2 s7); forest sightlines 20-40 blocks broken by trunks and ridges; city grids have long street sightlines "with crosswalks and parked cars as cover" (sg-2 s7); fences 1.5-2 high, roads 7-12 wide, plaza about 40 across, buildings 10-40 tall, ridges 15-30 (sg-2 s7, VISUAL_REFS). [MCC source / measured estimate] The numbers below are our targets.

### 7.1 Sightlines

The validator casts rays at eye height (ground + 1.62) from 6,000 random walkable points in 16 directions, up to 128 blocks, leaves and glass counted as blocking. Rules:

| Metric | Limit |
|---|---|
| Longest unbroken sightline | **<= 72 blocks** (hard fail above). Bow effective range in play is about 60-70. |
| 95th percentile | **<= 48** |
| Median | **<= 24** (MCC forests 20-40 [measured estimate]; open farms are higher) |
| Any straight street, road or river corridor | broken by a >= 2-high obstacle at least every **36 blocks** |
| Fraction of rays over 48 | <= 5 % |

[our design choice]. Our City District has 248-block avenues (AUDIT s5); they would fail this by 3.4x. Fixing a long avenue means: median planters, parked cars, lamp posts, a kink, or a bridge or an overpass.

### 7.2 Prop density and cover

- **Cover object:** any solid object >= 2 blocks high and >= 1 block wide that blocks arrows (car, hay stack, fence-and-hedge, stall, tree trunk with leaves, boulder, wall).
- **Prop spacing: a cover object every <= 10 blocks** along any 30-block walk in open ground; open-ground prop density >= **8 per 1,000 m2**, target 10-14. [our design choice]
- **Cover share:** >= **65 %** of walkable land cells have a cover object within 4 blocks (or are inside a building); >= **90 %** within 8.
- **Largest empty circle** (no cover object): radius <= **16** (hard 20). Wheat-field-style open spaces are allowed up to this limit (MCC fields are 30-60 across with fence lines and hay bales as cover, sg-2 s7).
- **Buildings:** 8-14 distinct building footprints, 12-30 blocks on a side, ground-floor entrances on >= 2 sides.

### 7.3 Height and verticality

- **Building heights 10-40**, >= 6 buildings taller than 15, none over 40 (landmark towers excepted, section 1.4). [MCC source] (VISUAL_REFS: "many buildings 10-40 blocks tall")
- **Ridges and cliffs 15-30 high**, >= 1 per quadrant, giving a visible elevation change of >= 12 within any 64-block walk in at least 60 % of the map.
- **Roof and upper-floor combat space:** >= 8 buildings with a walkable roof or upper floor and >= 2 access routes.
- Ground-height stdev >= 4, relief 12-40 (section 1.4).
- **Vertical routes:** every roof or tower with a chest has a way down that avoids a > 6 block drop.

---

## 8. Readability and look

Basis, [MCC source] sg-2 s10: "one dominant ground family, one accent family, one high-contrast gameplay colour"; MCC maps are saturated and toy-like with strong road language (white dashes, yellow lines, hazard chevrons).

### 8.1 Palette rules

| Rule | Limit |
|---|---|
| Dominant ground family (one hue family: grass and dirt, rust soil, snow, asphalt and concrete) | >= **50 %** of visible ground and floor surface |
| Secondary family | <= 25 % |
| Saturated accents (props, roofs, signs, cars) | <= 15 %, and individually placed, not a flood |
| **Reserved colours.** Pure red and red-orange (red concrete, red wool, red terracotta) and gold/yellow concrete | <= 3 % of visible surface each, never as ground, and never within 12 blocks of a pad or a crate site. Red is the border and the red/yellow team pads; yellow-gold is the crate. |
| **Pad colours** (the 10 team concretes) | not used for props within 12 blocks of a pad |
| Gameplay colour | chest bases (white/light grey) and one signature colour for the centre landmark |
| Nameplate readability | no glowing or striped surface (sea lantern, magma, red/white barber stripes) over 5 % of any 32 x 32 area |

A "ground family" is a set of block colours within 30 degrees of hue and with similar lightness; the validator uses a block-to-colour table for the top surface block of every column.

### 8.2 Border visibility

- The border is the vanilla red striped curtain, same as MCC (sg-2 s3: it "obscures terrain; builders should not rely on it for readability"). [MCC source]
- **Within 12 blocks of the start border** no red, red-orange or pink ground or large props (they hide the curtain).
- **Stage edges (84, 52, 26) must not run through the middle of a building or a chest nest** wherever avoidable: >= 70 % of each stage edge runs through open ground, road or a clear terrain edge, so the new border can be read. The game adds a particle wall at the next stage's edge during `NEXT SHRINK` (MCC does the same, sg-1 s1).
- **Skirt:** >= 24 blocks of rendered scenery beyond the start border on every side, with a skyline >= 20 tall (trees, cliffs, buildings) along >= 75 % of the perimeter, so players never see the void or an unfinished edge.

### 8.3 Landmarks and navigation

- **>= 2 landmarks per quadrant**, each >= 20 tall or a unique silhouette/colour, visible from >= 60 blocks, plus the centre tower. [our design choice] (MCC: red barn, windmill, coaster tower, ferris wheel, theatre sign: sg-1, sg-2 s7)
- **>= 4 main routes** (road, path, boardwalk or river) radiating from the pad ring to the outer zone; each route is readable (a different surface from the surrounding ground). [MCC source] "roads give natural navigation" (VISUAL_REFS)
- Interior signage: an identifying sign/colour on every building with chests, so players can tell "looted" from "unseen" (looted chests are tracked by the game; the building itself should read as a landmark).

---

## 9. Technical

### 9.1 World format and version conversion

Old SG maps are 1.4 to 1.8 era. Worlds from that era are Anvil (`region/*.mca`) with numeric block ids and a `Data` nibble. We run 1.21.1 (data version 3955), the 1.13 "flattening" and the 1.18 height change sit in between.

1. **Never edit the download.** Copy the world to a new empty working folder, run everything on the copy. Check `region/` for `.mca` (Anvil). If there are `.mcr` files the world is McRegion (pre-1.2): open it once in a 1.2-1.12 client to convert, then continue.
2. **Upgrade.** Two supported routes; use one:
   - **Paper itself on the copy:** `java -jar paper-1.21.1.jar --forceUpgrade --eraseCache` with the copy as the world folder (Paper passes the vanilla options through). The vanilla data fixers run the whole chain (numeric ids to block states, tile entity ids and signs to 1.20 front/back text, entity ids, biomes to 1.18 palettes). `--eraseCache` forces a relight.
   - **Amulet Map Editor**, converting a Java 1.12 world to the 1.21 format, if the Paper route leaves unconverted blocks. [our design choice]
3. **Verify.** The validator (9.3) diffs the converted world against the source: the count of non-air blocks inside the window must match within 0.5 %, no `minecraft:air` where the source had blocks, and no `minecraft:stone` placeholders for unknown ids. Typical legacy trouble: stained clay and glass colours, double slabs, doors, beds, banners and skulls, and some `Data` values.
4. **Biome.** Old biome ids can give swamp or desert tints after conversion. Set one consistent biome per ground family (WorldEdit `//setbiome`) so grass and foliage tint is predictable (palette rule 8.1).
5. **Height.** Shift the content so the reference ground is y 64-96 (WorldEdit `//move`), then re-run lighting.
6. **Completeness.** Every chunk in the border plus 24 blocks of skirt must exist. A missing chunk is generated by the server as terrain or void when the copied world loads. That is a **fail**.

### 9.2 Cleanup: what must be removed

[our design choice]. Done with WorldEdit scripts or by the validator's `--clean` pass on the copy, then re-validated.

| Remove | Why |
|---|---|
| `command_block`, `chain_command_block`, `repeating_command_block`, `structure_block`, `jigsaw`, `structure_void`, `barrier` | Execute commands or hide things; `enable-command-block` stays off, but they must not exist in the template (also hides in old redstone clocks). |
| `spawner`, `trial_spawner`, `vault`, `reinforced_deepslate` | Mobs and loot outside our tables. |
| **Signs**: every sign whose text has a `clickEvent` or starts with `/`. | Old command signs run commands on click. Keep plain-text decoration signs, rewritten to plain text, <= 120 signs. |
| Redstone: dust, repeaters, comparators, observers, pistons, sticky pistons, dispensers, droppers, hoppers, daylight sensors, target blocks, note blocks, TNT | Lag, exploits and unexpected map damage. |
| Lava and flowing water | Keep water sources only where static; <= 2,000 flowing-fluid blocks after settling; no lava within 8 of any walkable cell or chest. |
| Unsupported gravity blocks (sand, gravel, concrete powder, anvils, dragon eggs with air below) | They fall at chunk load. |
| All entities except decoration: mobs, minecarts, boats (keep <= 10 as map boats if `boat: true`), items, XP orbs, villagers, armor stands with names/tags | The game also purges legacy entities on load (`purgeUnsafeLegacyEntity`), but the template should be clean. |
| Existing chest contents, trapped chests' loot tables, barrels | All chest contents are replaced by the game; empty them and set no `LootTable` tag. |
| Per-world junk: `playerdata/`, `advancements/`, `stats/`, `data/` (maps, raids), `session.lock`, `uid.dat`, datapacks | Copied into every game world otherwise. |

### 9.3 Spawn chunks and loading

- Set the world spawn at the mound centre. The imported-map path copies the template into `mcc_hg_<id>` and loads it. The game must **pre-load every chunk of the border plus a 2-chunk skirt (about 20 x 20 = 400 chunks for 256)** and hold plugin tickets until the match ends (so scans, pads and crates never wait on chunk IO).
- Target: all chunks loaded and chests scanned within **15 s** (the countdown is 15 s; the build step runs before it).
- The vanilla spawn-chunk radius (gamerule `spawnChunkRadius`, default 2) is not enough by itself (5 x 5 chunks).

### 9.4 Budgets

| Budget | Limit | Basis |
|---|---|---|
| Chunks inside border + skirt | <= 420 | 20 x 20 + slack |
| Compressed region data (all files inside border + skirt) | **<= 30 MB** | Template copy and chunk load stay inside the pre-game window. [our design choice] |
| Block entities (chests ~180, signs, banners, heads, beds, flower pots, etc.) | <= 700 | Tile-entity ticking and scan time. |
| Chests | 140-220 (section 2.2) | |
| Decorative entities (item frames, paintings, armor stands, boats) | <= 64 | The game deletes all non-player entities at the end of a game; the template is untouched, so decorations are safe but must stay low. |
| Mobs and minecarts | 0 | |
| Flowing-fluid blocks | <= 2,000 | |
| Non-air blocks inside the border | <= 9 million | About 256 x 256 x 130 (a solid column down to y -64); trimming everything more than 12 below the lowest walkable surface cuts size 30-60 % if the budget is exceeded. |
| Pads | exactly 10 | |

### 9.5 Map metadata file: `map.yml` v2

**How the game reads imported maps today.** `ImportedSgLoader.loadAll` scans `plugins/McmSurvivalGames/worlds/<id>/map.yml` (SnakeYAML `SafeConstructor`) and reads only: `id` (`[a-z0-9_]{1,32}`), `name`, `center: [x, y, z]`, `radius` (clamped 32-1000, default 220), `boat`, `min_y` (default 1), `max_y` (default 200), `repo_world` (a world folder at the server root, `[a-zA-Z0-9_-]{1,64}`, no `..`). The folder needs `level.dat` and `region/`. The game uses `radius` as the **half-width** of a square border (`border.setSize(radius * 2)`), scans every chest tile entity within `radius`, tiers a chest as cornucopia if within 20 of the centre, builds pads with `TeamPads` between 24 and `min(48, radius - 12)`, and places crates at random spots. Unknown keys are ignored (`parseOne` reads only those keys), so v2 can be added without breaking the current loader.

**v2 adds the data the game cannot work out reliably.** All coordinates are world block coordinates. YAML, one file per map.

```yaml
schema: 2                      # required for v2; absent = v1
id: harbour_sg                 # [a-z0-9_]{1,32}
name: "Harbour SG"
credit:                        # kept for attribution; must be filled in
  source_map: "<original map name>"
  author: "<original author(s)>"
  origin: "<where it came from>"
  adapted_by: "<who>"
  adapted_on: 2026-12-01
repo_world: sg_harbour         # or the world folder next to this file
boat: false
min_y: 1
max_y: 200

center: [1024, 70, 1024]       # border centre = mound centre (x, y, z)
radius: 128                    # half-width of the START border (v1 key, kept)
border:
  shape: square
  half_width: 128              # same as radius
  stages:                      # absolute half-widths; timings come from config
    - { half_width: 84 }
    - { half_width: 52 }
    - { half_width: 26 }       # final shrink target = Last Stand
  last_stand:
    half_width: 26
    centre: [1024, 1024]       # default = centre; offset <= 16 only if allowed (open question 3)

mound: { center: [1024, 70, 1024], radius: 7, height: 4, landmark_height: 30 }

pads:                          # exactly 10, in ring order (angle 0 = +x, 36 degree steps)
  - { slot: 0, center: [1064, 70, 1024], half: 2, y: 70, yaw: 90.0 }
  # ... slot 1-9
build_pads: false              # true: the game builds the pads at the ring radius itself

chests:                        # every chest in the world, exactly; the game also scans and warns on mismatch
  - { pos: [1030, 71, 1022], tier: centre,  kind: centre }
  - { pos: [1088, 74, 980],  tier: normal,  kind: interior }
  - { pos: [1102, 91, 1130], tier: rich,    kind: roof }
  # kinds: centre | interior | open | roof | hidden ; tiers: centre | rich | normal

crate_sites:                   # >= 12, 3 per quadrant
  - { pos: [1090, 70, 960], quadrant: 0, band: outer }    # outer 56-116, mid 30-74, inner 16-42
  # ...

landmarks:
  - { name: "Clock Tower", pos: [1100, 70, 1010], quadrant: 1, height: 34 }

validation:                    # written by the validator, checked at load
  tool_version: 1
  world_hash: "sha256:..."
  date: 2026-12-01
  counts: { chests: 180, centre: 12, rich: 14, land_m2: 57700, pads: 10, crate_sites: 12 }
  result: pass
```

Rules for the file:

- **Required for v2:** `schema`, `id`, `name`, `credit`, `center`, `border`, `mound`, `chests`, `crate_sites`. `pads` is required unless `build_pads: true`.
- **Required game changes (not done here):** (1) read `chests` with their `tier` and `kind` and skip the scan when `validation.result: pass`; (2) read `pads` and `crate_sites`; (3) read `border.stages` and `last_stand.half_width`; (4) log and refuse to start a map whose file is v2 but whose `validation.result` is not `pass`; (5) drop the radius-20 tier rule for the `tier` field.
- `radius` stays so the current loader still starts the map; with `radius: 128` it would build the border at 256 across.

---

## 10. Acceptance checklist and adaptation workflow

### 10.1 Acceptance checklist

Every line is pass/fail and measured by the validator unless marked (manual). "N" is the nominal 256 case; limits scale with the final side S where stated.

**A. Format and technical**

| # | Check | Pass |
|---|---|---|
| A1 | World is Anvil and has a 1.21.1 data version on every chunk | 100 % of chunks |
| A2 | Every chunk of border + 24-block skirt exists | 0 missing |
| A3 | Banned blocks (9.2) | 0 |
| A4 | Signs with `clickEvent` or `/` text | 0 |
| A5 | Mobs, minecarts and item entities | 0; decorative <= 64 |
| A6 | Block entities | <= 700 |
| A7 | Compressed region data | <= 30 MB |
| A8 | Void columns inside the border | 0 |
| A9 | Flowing-fluid blocks / lava near walkable cells | <= 2,000 / 0 within 8 |
| A10 | Unsupported gravity blocks | 0 |
| A11 | Legacy conversion diff vs source (non-air count, window) | within 0.5 % |
| A12 | `map.yml` v2 parses, ids valid, validation block present | yes |

**B. Playable area**

| # | Check | Pass |
|---|---|---|
| B1 | Final border side S | 224-288, multiple of 16 |
| B2 | Land share of the border | 85-92 % (water <= 12 %, <= 20 % with boats) |
| B3 | Extension build share | <= 15 % of area |
| B4 | Border centre vs mound centre | Chebyshev <= 8 |
| B5 | Ground relief p95-p5 | 12-40 (hard <= 70); stdev >= 4 |
| B6 | Walkable ground y; structure top | 40-120; <= 200 |
| B7 | Headroom over walkable cells | >= 3 |
| B8 | Stage edges (84/52/26 at S=256; fractions 0.656/0.406/0.203) cross open ground | >= 70 % of each edge |

**C. Density and chests**

| # | Check | Pass |
|---|---|---|
| C1 | Total chests | 2.5-3.8 per 1,000 m2 of land (N: 140-220) |
| C2 | Centre chests | exactly 12 on the mound |
| C3 | Rich chests | 6-10 % of the total, >= 2 per quadrant, >= 70 % beyond Chebyshev 52 |
| C4 | Max distance from land to nearest chest | <= 30 (fail > 34); p95 <= 18; mean <= 10 |
| C5 | Min chest spacing | >= 6 same floor (>= 3 horizontal and >= 4 vertical otherwise) |
| C6 | Chests in any 12-block radius (outside mound) | <= 5 |
| C7 | Quadrant share | each 21-29 % of non-centre chests |
| C8 | 64 x 64 cell density | each 3.5-7.5 per 1,000 m2, CV <= 0.25 |
| C9 | Placement mix | interior 40-50, open 25-35, roof 10-16, hidden 9-15 (percent) |
| C10 | Chest within 10 of a pad centre | 0 |
| C11 | Chests within 25 of each pad | 4-9, spread <= 3 |
| C12 | Chest within 6 of stage-1/2 border edge, or within 3 of the start border | 0 |
| C13 | Chests are `Chest` tile entities with no loot table set | all |

**D. Centre, spawns, crates**

| # | Check | Pass |
|---|---|---|
| D1 | Pads | exactly 10, 5 x 5, flat (all 25 blocks within +-0 of pad y), >= 4 headroom |
| D2 | Pad radius from centre | 40 +- 1.5 (36-42 allowed if all equal within 1.5) |
| D3 | Pad angular spacing | 36 +- 4 degrees |
| D4 | Pad edge to Last Stand box edge | >= 2 (Chebyshev nearest pad edge >= LS half + 2) |
| D5 | Pad edge-to-edge between any pair | >= 14 |
| D6 | Pad height spread; slope; water within 4 | <= 4; <= 1:4; none |
| D7 | Walking path pad to mound edge | within +-10 % of the median; no drop > 12 |
| D8 | Lines of sight from each pad | <= 3 of the other 9 pads |
| D9 | Mound | r 7 +- 1, 3-6 high, 12 chests on 3 levels |
| D10 | Centre landmark | >= 28 tall, visible from >= 80 % of land |
| D11 | Last Stand box | contains the mound, >= 8 normal chests, >= 6 cover objects, >= 2 height levels, >= 4 entries, no pad |
| D12 | Crate sites | >= 12, 3 per quadrant (one per band), each passes 6.3 |
| D13 | No crate site within 12 of a pad or the mound edge; >= 60 apart where the bands overlap | yes |

**E. Cover, sightlines, look**

| # | Check | Pass |
|---|---|---|
| E1 | Longest sightline; p95; median | <= 72; <= 48; <= 24 |
| E2 | Straight corridor with no >= 2-high break | <= 36 |
| E3 | Open-ground cover objects | >= 8 per 1,000 m2 |
| E4 | Land within 4 of cover | >= 65 % (within 8: >= 90 %) |
| E5 | Largest empty circle | <= 16 radius (fail > 20) |
| E6 | Building heights | 10-40; >= 6 taller than 15 |
| E7 | Ridge/cliff features 15-30 high | >= 1 per quadrant |
| E8 | Dominant ground family | >= 50 %; saturated accents <= 15 % |
| E9 | Pure red and gold surface | <= 3 % each; none within 12 of a pad or crate site; none within 12 of the start border |
| E10 | Landmarks | >= 2 per quadrant (>= 20 tall) + centre tower |
| E11 | Skirt | >= 24 blocks, skyline >= 20 tall on >= 75 % of the perimeter |
| E12 | (manual) Walk-through: pad to mound, to a rich chest, to a crate site and to the Last Stand, in the `/mcm fast` build | no stuck points, no unreachable chest |
| E13 | (manual) Credit | original map and author named in `map.yml` and in the README map list |

### 10.2 Validator tool: what it should compute

Described only. Run `validate_sg_map --world <folder> --meta map.yml --out <dir> [--clean] [--strict]` on a world folder (a Python tool using an Anvil/NBT library is enough; no Minecraft server needed). Exit code 1 if any check fails; `--strict` also fails on warnings.

1. **Format census.** Region format, data version per chunk, chunk coverage over border + skirt (list missing chunks), region and total size, tile entity and entity counts by type (from `region/*.mca` and `entities/*.mca`).
2. **Surface model.** For every (x, z) in the border + skirt: top solid block (non-leaf), top block including leaves, ground height, liquid flag, headroom, walkable flag (solid below, 2 free above, not liquid). From this: land share, relief percentiles, height stdev, void columns, cliffs, cover mask.
3. **Block census.** Non-air count, banned-block hits with coordinates (command blocks, redstone, hoppers, spawners and the rest of 9.2), signs with their text, lava and flowing fluid counts, unsupported gravity blocks, fluid near chests.
4. **Chest model.** Every `minecraft:chest` block entity: position, double-chest merge, category (interior if a solid block overhead within 12 and walls on >= 2 sides; roof/upper if >= 6 above local ground; hidden if visible from <= 3 of 8 directions at 8; else open), tier from `map.yml`, distance to centre and to each pad, quadrant and 64 x 64 cell, whether it has a loot table or contents.
5. **Density maps.** A distance transform from the nearest chest over all walkable land: max, p95, mean, and a heat map; zone counts (Z0-D), quadrant, octant and cell tables, min spacing per floor, max chests in any 12-block radius (spatial index).
6. **Pad checks.** Radius, angular spacing, flatness, headroom, edge-to-edge spacing, Chebyshev clearance to the Last Stand box, path length from every slot to the mound edge (A* on the walkable mask, 8-neighbour, step height 1), drop heights on the path, line of sight from each pad centre at eye height to every other pad centre.
7. **Sightline sampling.** 6,000 random walkable points x 16 azimuths (plus 4 pitches for roofs), 3-D voxel ray march (Amanatides-Woo) at eye height 1.62 to 128 blocks, leaves/glass blocking, bars and fences by hitbox table; report max, p95, median and a "worst 20 rays" overlay; straight corridors found by scanning each row and column for runs with no >= 2-high obstacle.
8. **Cover metrics.** Cover objects by connected component of >= 2-high solids (excluding terrain walls over 8 high, counted as terrain), density per 1,000 m2, share of land within 4 and 8, largest empty circle (distance transform of the cover mask); building footprints and heights (component analysis of non-natural blocks above ground > 4); ridge heights.
9. **Palette.** Top-surface block to average colour (a lookup from the 1.21 block colour table), HSV family clustering, dominant and secondary family shares, saturated-accent share, red and gold share, red/gold/pad-colour hits within 12 of pads, crate sites and the start border.
10. **Crate sites.** Per site: 9 x 9 flatness, open sky over the 3 x 3, headroom, liquid/ice/foliage, chests within 4, distance to pads and mound, quadrant and band; count per quadrant and per band; check the zone rules at each of the four announce times against the stage table.
11. **Metadata cross-check.** Compare `map.yml` against the world: every chest in the world is in `chests` and vice versa, tier and kind match the computed ones, pads and sites exist, `radius` equals `border.half_width`, the stage radii are in the ratios of the table.
12. **Outputs.** `report.json` (all numbers and a pass/fail per check id), `report.md` (the checklist with values), `overlay.png` (top-down: border stages, pads, chests by tier and kind, crate sites, loot-gap heat map, sightline worst rays, no-chest circles, cover mask), and `suggestions.json` (greedy farthest-point candidates to add chests where the loot gap is largest, with flat nearby blocks; candidate places to cut a sightline; the nearest legal pad positions if the ring fails).
13. **`--clean` mode.** Applies the safe removals of 9.2 to a copy (never in place) and writes a change log.

### 10.3 Adaptation workflow

1. **Convert and clean** (9.1, 9.2) on a copy. Run the validator to get the baseline report (what the map is, before any change).
2. **Measure.** Find the usable footprint L, land share, relief, existing chest count and distribution, sightline profile, biggest buildings and landmarks. Decide: reject (section 1.3), extend, or crop.
3. **Choose the centre and the window.** Pick the mound site: the most central, most landmark-rich open spot that can take a 14-wide mound and a 52-wide Last Stand box with cover, ideally a hill or a bowl. Pick the 256 (224-288) window around it so that each quadrant holds >= 2 landmarks and ground is continuous to the edge.
4. **Crop or extend.** Clear everything outside the window except a 24-block scenery skirt (with a skyline); fill extension strips (<= 15 %) and blend the seams; trim region files outside the skirt. Re-run: B1-B6.
5. **Normalise the look.** Fix biome and tints, apply the palette rules (dominant ground family, strip red/gold surfaces near the edge, pads and crate sites), add edge cover and the skyline.
6. **Chests.** Delete the source chests' contents, count by zone and quadrant, then add or remove chests until C1-C13 pass: add in the largest loot gaps first (the validator's suggestions), prefer the placement categories that are under their share (interior, roof, hidden), remove clusters of > 5 and chests within 10 of the pad ring, mark `rich` chests in hidden and roof spots in the outer zone, build the 12 centre chests on the mound.
7. **Pads.** Pick the ring rotation (0-18 degrees) that gives the flattest ten sites on the r=40 ring; flatten 7 x 7 under each pad, clear 4 blocks above, add 2 cover objects between neighbours until the line-of-sight rule passes; equalise the walking path to the mound (add or remove a rock or wall until within +-10 %).
8. **Centre and Last Stand.** Build the mound (plateau or bowl), landmark tower, the Last Stand box's cover, entries and chests. Confirm no pad inside the box and pad clearance (D4).
9. **Crates and cover.** Place >= 12 crate sites (3 per quadrant, one per band) and clear their 9 x 9. Add props until E1-E5 pass; break any straight corridor longer than 36 and any sightline above 72.
10. **Write `map.yml` v2**, with `credit` filled in.
11. **Validate** until the report has no failed check. Then a manual walk-through (E12) and a `/mcm fast` solo game start-to-overtime on the real server to confirm the pads, chest scan and crate sites against the log.
12. **Freeze.** Store the validated world, `map.yml` and `report.md` together; any later edit re-runs the validator.

---

## 11. Uncertainties and open questions

### 11.1 The five least certain numbers

1. **Chest count (~180).** The earlier 310 came from reading a hall-of-fame stat ("Quig 133 chests looted") as one game; it is almost certainly a cumulative MCC Live total and says nothing about map size. Real MCC per-map counts were not found. 180 is a design judgement from looting throughput and building count. [our design choice, low confidence]
2. **Last Stand size (52) and pad ring radius.** Both come from perspective frames (a pad width of 4-5 blocks assumed). The error on lengths is about +-40 %. MCC says only "larger than one block". The pad ring r=40 is chosen against this evidence (MCC looks like r about 15-22), to separate the final fight from the spawn ring.
3. **Stage radii and timings (128 / 84 / 52 / 26, 5:00 first shrink).** MCC publishes no radii; only the "first shrink about 5 min" and "holds 20-90 s" observations. The 5:00 start and timings come from the working-tree config, the radii are ours.
4. **First encounter 0-40 s after grace, first kill 60-120 s.** A crude greedy walk simulation plus geometry, no MCC measurement at all; the simulation was rejected as a source because ring neighbours converge regardless of density.
5. **Crate timings (+0:40, +2:30, +6:00, +7:30).** MCC does not publish them; they are fitted to our stage table.

### 11.2 Open questions for the owner

1. **Square Last Stand, concentric with the mound.** The spec keeps MCC's concentric Last Stand and fixes the "same plaza" problem with pads outside it, terrain and time. Or do you want the final box offset from the spawn mound (up to 16 blocks, border centre tween needed)? Default in the spec: no offset.
2. **Pad ring radius 40.** It deviates from MCC (about 15-22) to clear the Last Stand box. Is the 7.1 s sprint to the mound and a 24.7 gap between neighbours acceptable, or do you want MCC-tight pads (about r=20) and a smaller final box?
3. **Stage radii.** The working tree uses 60 % / 35 % of 124 (74 / 43). The spec uses 84 / 52 / 26 of 128 (66 % / 41 % / 20 %). Do you agree with changing the engineering to absolute per-map radii?
4. **Chest volume.** ~180 chests (about 4.5 per player) is 3-5 times today (32-65). Is that right, or do you want fewer (say 140) or a weaker loot table?
5. **`rich` tier.** Do you want a third loot tier (the spec's "rich"), or only the two tiers the code has today?
6. **Rejecting small maps.** The spec rejects any source under 192 usable blocks. Should small classic maps be allowed as a "compact" class (about 192, 24-32 players) instead?
7. **Credit and licensing.** Classic SG maps have authors. Should every adapted map carry a credit line in the lobby or in the map card, and do you need permission from builders before use?
8. **Combat model and the sightline numbers.** The 72-block sightline limit assumes 1.9+ bows; if SG moves to 1.8-style combat the limit may need to be shorter.
9. **Pad assignment.** Random each game (the spec) or fixed by team colour for a tournament?
10. **Validator language.** Python (spec assumption) or a Java tool in the repo next to the plugin?
