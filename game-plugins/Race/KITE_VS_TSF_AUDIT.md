# Kite Festival vs Terra Swoop Force (TSF): audit and final change list

Audit only. No code, config, `plugins/` or server change; nothing committed. Written for the Sonnet implementer, who works from this file **without asking the owner**. This file **supersedes `KITE_FIXPLAN.md`** wherever they differ (section 4 maps every FIXPLAN item to its new status). `ELYTRA_AUDIT.md` stays valid as background.

Inputs: Noxcrew *Terra Swoop Force* v1.1.5 (Java 1.16.4 world, datapack `N-TSF-DP`, resource pack), extracted to the session scratchpad and read as data only (block data read with `_candidates/tools/mca2tg.read_box`; `.mcfunction`/predicate JSON read as text; nothing from the download was executed). Kite: `maps/b/KiteCourse.java`, `maps/b/KiteFestival.java`, `tools/b/KiteV.java`/`KiteGlide.java`, `tools/b/out/kite_validation.txt` + `kite_profile.csv` + `kite_festival.mcmdump.gz` (generated 2026-11-24; the generator has not changed since), `RaceGame`/`CrashCheck`/`MapFeatures`, `config.yml`. Clouds 2 boost: `AceRace .../world/WorldRace.java` l.218-229 + `worlds/clouds2.yml`.

Evidence images: `previews/kite_vs_tsf/` (scripts that made them in `previews/kite_vs_tsf/src/`):
- `01_pov_tsf_vs_kite.png`: rider's-eye views, TSF tunnels 1 and 3 (top) vs Kite 20-26 blocks before slalom 1, needle 3, lift 2 (bottom).
- `02_rhythm_width_height.png`: free width and height of the flight space along the course: TSF tunnel 1, tunnel 3, Kite.
- `03_tsf_t1_top_and_side.png`, `04_tsf_t3_top_and_side.png`: whole tunnels, top and side.
- `05/06/07_tsf_t*_pov_sheet.png`: six POVs per tunnel.
- `08_opening_sizes_to_scale.png`: TSF's tightest squeezes vs Kite's openings, to scale.

Caveats: renders are unlit voxel ray casts (TSF's caves are dark in game and lit by its sea lanterns/glowstone; the renders show geometry, not lighting). Nothing was flown in game. TSF numbers are measured from the world blocks; Kite numbers come from its validator and dump.

---

## 1. What TSF is, measured

TSF's flying is four **tunnels** (`predicates/zones/tunnel1..4.json`), each a closed rock tube that you glide down. The rest of the map (story, lobby, pods, NPCs) is irrelevant here.

| | TSF tunnel 1 | TSF t2 | TSF t3 | TSF t4 | **Kite Festival** |
|---|---|---|---|---|---|
| Length flown | 1,319 | 1,370 | 1,380 | 1,318 | **1,426** |
| Height lost | 181 | 207 | 213 | 154 | **218** |
| Average slope | 1:7.3 | 1:6.6 | 1:6.5 | 1:8.6 | **1:6.5** |
| Free width p10/median/p90 | 26 / 49 / 82 | 23 / 42 / 101 | 23 / 50 / 91 | 29 / 53 / 89 | **37 / 37 / 37 (constant)** |
| Free height p10/median/p90 | 28 / 38 / 63 | 25 / 39 / 202 | 25 / 39 / 112 | 29 / 38 / 62 | **~40 / 58 / 66 (floor to crest)** |
| Tightest point | 17 x 19 | 13 x 15 | 11 x 11 | 35 x 24 | **lime 9x9, orange 6x6, red 3x3 / 1-wide, finish 1x12** |
| Squeezes (area < 500) | 2 | 5 | 5 | 3 | **25 flat wall screens** |
| Chambers (area > 2,000) | 3 | 6 | 4 | 2 | **0** |
| Rings / gates | **none** | none | none | none | 25 screens with 3 openings each |
| Boost, rockets, updrafts | **none** | none | none | none | 6 rockets + 11 refills of 2 |
| Mid-course checkpoints | none (restart the tunnel, 60-90 s) | | | | 5 wall ledges |

So **Kite already has TSF's length and slope**. What it does not have is everything else in the table. TSF has no rings, no boosts and no rockets at all: the flying is good because of the shape of the space.

### What TSF does that Kite lacks (side by side)

| # | TSF | Kite today | Evidence |
|---|---|---|---|
| A | **The geometry is the direction.** A closed tube: there is only one way, you always see 60-150 blocks down it, and the exit is brighter than the walls (light blocks cluster at section exits and the end: t1 has 427 of its 783 sea lanterns in the last ~120 blocks, the final stretch plus the landing camp you fly towards). | A flat full-width painted wall every 25-30 blocks. 20-26 blocks out, the next gate fills the whole view, and through the opening you see only the next painted wall. | `01`: top row vs bottom row |
| B | **Breathing rhythm.** Squeezes of 17-25 wide alternate with chambers of 60-100 wide (up to 160-245 tall) every 150-300 blocks. Narrow = fast and tense, wide = relief and a choice. | One constant 37-wide trench, 40-66 tall, 25 identical events and three 170-250 block hairpins with nothing in them. | `02` |
| C | **Openings are big.** Even the hardest tunnel's tightest squeeze is 11x11; the first tunnel's is 17x19. Difficulty rises tunnel by tunnel (17 -> 13 -> 11), not gate by gate. | The easy line is 9x9 (smaller than TSF's hardest squeeze), the finish everyone must take is a 1x12 slit. | `08` |
| D | **Natural materials, one palette per section** (grey stone, granite/terracotta, emerald crystal, lava cavern, packed ice, nether). Walls are quiet; detail (vines, waterfalls, crystals, lights) is inside the space, where the pilot looks. | Stripes of white/yellow/blue/pink/purple wool, kite murals, bunting, 64 block types; the balloons and islands sit outside the walls where nobody looks. | `01`, `03`, `04`, ELYTRA_AUDIT K1 |
| E | **Ceiling moments.** The roof is always there, 25-40 above you; low roofs, arches and the gap between two waterfalls give the speed feel. | Open sky above a 58-tall trench: no surface near the pilot except the next wall. | `01`, `02` |
| F | **Readable hazards, forgiving walls.** Touching the floor or a liquid inside a tunnel kills (`predicates/death.json` = on ground or in liquid, inside `tunnel_death`); waterfalls and lava falls are the obstacles. A wall graze only costs speed (players have Resistance 255, no damage). | Wall slam = crash (good, same idea), but the floor is safe (`floor-kills: false`), so a racer who lands walks; 21 timed movers; leaving over the crest is possible. | `predicates/death.json`, `tunnels/update.mcfunction` |
| G | **No rockets, no boosts.** Speed comes from diving and the slope. Skill = line choice and pull-up timing. | The fast line needs 8 rockets (20/29 gates without them); rockets are hoarded. | `kite_validation.txt` FAST/FAST' |
| H | **Start = drop into the mouth.** You stand on a ledge ~10 blocks above the open tube mouth (spawn 317 234 673, tube top y 224 at z 708) with the tunnel visible below and ahead; the timer starts when you enter the tube. | A 37x7 gantry, glass barrier, floor drops 3 s after GO, then two wall-to-wall 37x7 letterboxes and a huge blue banner. | ELYTRA_AUDIT K6, `kite_start.png` |
| I | **Finish = the whole cross-section.** `tunnel1_end` is a slab across the full tube (x 260-407, y 0-225, 11 deep), then the tube opens into a landing camp. | 1x12 slit in a black/white wall, a hedge choke and a chicken pen behind it. | `tunnel*_end.json`, ELYTRA_AUDIT K3 |
| J | **Death feels like a reset, not a punishment**: a 6x6x6 particle burst in your suit colour + `glider.death` sound for everyone within 50, instant respawn, ms timer on the action bar, personal best and a par time per tunnel. | Chicken-hurt sound and a chat pun; respawn standing on a ledge (or at the gantry if before s 270). | `tunnels/player_death_effects.mcfunction`, `update_timer.mcfunction` |
| K | **Splits around pillars** (t1 z 1268-1348: the tube forks around a rock pillar, two equal lines; several 3-6-run cross-sections in t2/t3): a choice you read from the shape, not from a sign. | Choices are three framed holes side by side with E/M/H letters. | `03` (the split in the middle of the top view) |

Where Kite is **already better than TSF** and must keep it: a validated generator, a validator with a glide model, a sealed course, moving obstacles the owner asked for, bonus lines for points (MCC scoring), and checkpoints (a 40-player race cannot restart the whole course like a solo TSF run).

Boost feel: TSF has none. The owner's reference is **Clouds 2**: inside a 7-block sphere around a ring, while gliding, velocity is **set** to `look direction x 2.2` b/t (44 b/s), 40-tick cooldown per ring, firework launch sound + 20 firework particles (`WorldRace.java` l.218-229, `clouds2.yml` `boost-strength: 2.2`, radius 7). That is a much bigger kick than FIXPLAN's additive 0.35; this plan follows Clouds 2 (E1).

---

## 2. Final change list for Kite Festival

Line numbers are for the files as of 2026-11-30 and will drift; method/constant names are the anchors.

**Before you start:** another agent (Hylur redesign) may add the same engine pieces. First `grep -rn "AIR_BOOST\|airSpeed\|minRockets\|floorKills\|glideNextTick" game-plugins/Race/src`. If an equivalent already exists, use it and adapt the names here; do not add a second one. Do not touch Loop Lake / Frozen Canal files (another session edits them) or `TsfView.java` / `tools/tsf/` (TSF import work).

Effort is in agent-days (one Sonnet agent, including the validator reruns noted).

### DO NOW (all of these, in this order)

#### N1. Shared engine pieces (section 3: E1-E6). 2 d
Build E1-E6 exactly as specified in section 3 first; Kite is the first user. Acceptance: `mvn -q -f game-plugins/Race/pom.xml package` builds (or the project's usual Race build); `tools/b/kite_render.sh` still compiles the model classes.

#### N2. Start: drop into the canyon (TSF H; FIXPLAN M6). 0.25 d
- `src/main/resources/config.yml` `elytra.floor-drop-delay-seconds: 3` -> `0`. (The deployed copy in `plugins/` is not yours to edit; note it in the report for the owner.)
- `KiteCourse` static block: **delete** the `drop 1` and `drop 2` `screen(...)` lines (l.237-238, the two 37x7 letterboxes). The first gate is now `drop 3` at s 88.
- `KiteFestival.screen()` style 0 background: no blue banner, see N4.
- Acceptance: `kite_validation.txt` gantry check still passes; render `previews/kite_festival_start.png` shows open canyon and the first lime opening in the centre third of the image.

#### N3. Openings: one big centred lime, bonus openings out of its way (TSF C; replaces FIXPLAN M3). 1.5 d
In `KiteCourse`:
- `WE = 9` -> **`15`** (lime square). `WM = 6` -> **`9`** (orange square). `WH = 3` stays (red 3x3, owner's hard line). `GAP = 5` stays.
- Mast slots (`masts()`): lime slot 9 -> **13**, orange slot 5 -> **5**, brutal 1 -> **1**; positions: lime dx **0**, orange dx **-14** (or +14, alternate per row), brutal dx **+12** (or -12, the other side).
- New layout rule for every 3-line gate (`row()` and `stack()` both replaced by one `gate(seg, name, leg, z, side)` helper): lime at **dx 0** on `safeY` (slalom 1/2 and swing 1/3 may use dx **+-3** for a gentle slalom, nothing more); **orange directly above the lime** at dx 0 on `fastY`, pushed up to `lime top + GAP` if `fastY` is lower than that; **red 3x3 beside the lime** at dx **+-14** (`side` alternates per gate) at the lime's centre height. Where the crest is too low for the orange (orange top > crest - 3), put the orange at dx **-14/+14** opposite the red, same height as the lime, and shrink nothing.
- Tubes (`Tunnel Split`): safe tube inner **11 -> 15**, fast tube **5 -> 7**; recheck the two path arrays so the tubes do not touch (min 5 rock between them; move `sx`/`fx` apart if needed: sx +9, fx -12).
- `KiteFestival.labels()` call at the end of `screen()` (l.236): **delete** the call and the method (the colour is the sign; the start signboard explains it).
- `KiteFestival.gateDeco()` (l.310): delete the lane flags block (l.324-344); keep the crossbeam and the wall-top lantern poles.
- `KiteFestival.frameBlock()` (l.267): lime frame ring m==1 = **`verdant_froglight` solid** (no checker with wool), m==2 = `lime_terracotta`, m==3 = `black_wool` stays only for orange/red; lime gets m==3 = rock (the wall palette, N4) so the lime reads as a lit cave mouth. Refill gates keep the gold/glowstone m==2 ring.
- Movers keep their targets by tier; `portcullis()` sizes follow the hole automatically. Remove the three tutorial movers: in `movers()` `plan` delete `{"drop 3",...}`, `{"slalom 1",...}`, `{"slalom 2",...}` (TSF t1 opens with no hazards; difficulty grows later).
- Acceptance (`sh tools/b/kite_render.sh`, then `tools/b/out/kite_validation.txt`): all gates seal; "openings of a gate at least 5 apart"; SAFE no-rocket line passes every gate with **closest clearance >= 2.0** (was 0.15); FAST with rockets passes every gate; mover rule (closes its line >= 20%, easy open >= 50%) holds for the remaining 18; **new check `sightlines()`** in `KiteV` (see N10) passes.

#### N4. Quiet rock walls, TSF-style palettes, lower crest + a lid (TSF A/D/E; replaces FIXPLAN M4). 1.5 d
- `KiteFestival.wallCol()` (l.145): no `CANVAS` stripes, no `post` shroomlight/log columns, no `mural()`, no `BUNTING` carpet on top. The whole wall column is rock in **horizontal strata**: `b = STRATA[leg].at(y + noise)` where the band index is `floorDiv(y + round(fbm2(s*0.05, y*0.1)*3), 4)`. Palettes (avoid lime/orange/red hues, they are the line colours):
  - leg A + turn 1: `smooth_sandstone`, `sandstone`, `cut_sandstone`, `white_terracotta`, `light_gray_terracotta`
  - leg B + turn 2: `stone`, `andesite`, `tuff`, `calcite`, `polished_andesite`
  - leg C + turn 3: `brown_terracotta`, `terracotta`, `yellow_terracotta`, `mud_bricks`, `packed_mud`
  - leg D: `deepslate`, `tuff`, `cobbled_deepslate`, `polished_blackstone` (dark, so the white finish arch pops)
  Keep `moss_block` caps on the lowest band and vines (`vine` on the canyon side, 1 in 12 columns, hanging 3-8 down from the crest) as the only decoration, like TSF's vine curtains.
- `screen()` style 0 and style 2 background: the same strata palette as the wall at that s (the gate looks like a rock wall with a cave mouth). Style 1 masts: `stripped_spruce_log` posts only, no wool stripes, `shroomlight` every 7 kept. Delete `mural()`, `CANVAS`, `KITE` (only used by murals/banners; `skyKites()` uses `KITE` too: keep a local copy there).
- `KiteCourse.ensure()` (l.322-329): crest `mx + 16` -> **`mx + 12`**; keep `+16` and the `171` cap for `i < 40` (gantry view). TSF height median is 38; this brings Kite's trench from ~58 to ~45-50 between gates.
- **Lid** (new, TSF E: the tube has a roof): in `KiteFestival.hazards()` add, for every 5x5 cell that is canyon interior, one hazard region from `crestY(s_max_of_cell) + 4` up to `320`. Merge runs like the existing greedy loop. Without it, a racer can rocket over a gate above the crest (today already possible; with the lower crest easier). The crest strings and wall-top lantern poles are at crest+1..+7 at the walls: move lantern poles to crest+1..+3 and strings to sag `<= cr + 3`, so nothing decorative sits inside the lid.
- `floorProps()`: keep lantern posts, delete the striped stalls (they are wool stripes at floor level).
- `crestStrings()`: keep (above the line, frames the sky).
- Acceptance: validator seal check passes ("0 outside cells"); **new KiteV check `lid()`**: every air cell above `crestY+3` over the canyon interior is inside a hazard region; block types drop (expect ~45-50; the >= 25 richness check must still pass); `previews/kite_festival_iso.png` shows rock canyons with coloured holes only.

#### N5. Hairpins become chambers with a split pillar; rock arches as roof moments (TSF B/E/K; replaces FIXPLAN S4 "dead stretches"). 1.5 d
- **Variable width**: add `public static double hw(double s)` in `KiteCourse`: `18.5` on the legs; **`26`** inside each turn piece; cosine ramp over the **25 blocks** before and after each turn. Replace `HW` with `hw(s)` in `KiteFestival.canyon()` (the `in`/`wall` tests, l.126-131), `clearOfCanyon()`, `crestStrings()` (`HW + 0.8`), `floorProps()` (the 17/12 offsets become `hw-1.5`/`hw-6.5`), `screen()` (`xa/xb`, `ha`), `hazards()` input and `feats()` trigger regions. Keep the constant `HW` for the gantry and the field. Check the turn outer wall stays inside the slot: turn 1/3 outer radius `55 + 26 + 1.6 = 82.6` -> z 242.6 < 250, turn 2 -> z -242.6 > -250 (ok).
- **Split pillar** in each turn (TSF t1's fork): a rock column (leg palette), radius **4**, floor to crest, centred on the centre line (r 55) at **`s = turn.s0 + 0.2 * turn.len`** (s ~203, ~695, ~1189), so the safe line (r 65, outside) and the fast line (r 44, inside) pass on either side. Add `vine` and one `verdant_froglight` column face on the safe side, `ochre_froglight` on the fast side (colour says which side is which line). The apex wrecking-ball pendulums stay (owner wanted movers).
- **Rock arches** ("roof moments", TSF's low ceilings): 6 blocks deep along s, wall to wall, solid rock from `archBottom(s) = max(safeY, fastY)(s) + 9` up to the crest, at **s = 230, 300, 720, 790, 1210, 1280** (two per turn, after the split pillar and before the exit). Never within 15 of a screen, of a turn-exit ring (N6) or of the pillar. (The turn pieces: turn 1 s 168-341, turn 2 s 661-834, turn 3 s 1154-1327.) Underside hung with `vine` and 2-3 `pointed_dripstone` tips no lower than `archBottom - 2`.
- Acceptance: validator SAFE/FAST lines clear every arch with clearance >= 3; the hairpin speed loss in `kite_validation.txt` does not get worse (record the before/after "speed min" in the turns); seal + lid checks pass; `previews/kite_festival_top.png` shows wide bowls at the three turns.

#### N6. Boost rings, Clouds 2 feel (owner; engine E1). 0.5 d (+ validator 0.5 d)
- Boost on the **lime opening** of: `slalom 1`, `tunnel exit` (safe tube mouth), `lift 2`, `ring stack`, `low arch`, `needle 2`, `swing 2` (7 gates: never within 50 blocks before a turn, never on a stacked climb-out). Plus one **freestanding lime boost ring** at each turn exit (3 rings): `s = turn.s1 + 12`, centre `(legX, safeY(s) + 0.3)`, inner 15, 2-thick `verdant_froglight` + `lime_terracotta` frame on two rock legs to the floor (frame is solid; validator must see the safe line through it).
- Data: `KiteFestival.feats()` adds `f.zones.add(MapFeatures.Zone.airRing(name, cx, cy, cz, dirX, dirZ, radius = 7.5, speed = 2.0))` for each (E1 factory). Direction = travel direction of the leg (`travel(sc)` along z; for the turn-exit rings the next leg's direction).
- Values: **speed 2.0 b/t** (40 b/s; Clouds 2 is 2.2 in open sky, Kite is a canyon with a wall-slam rule), **look weight 0.5**, **cap 2.2**, **cooldown 40 ticks**, glide required.
- Validator: `KiteGlide.fly(...)` gets boost waypoints: when the simulated path crosses a boost plane inside the radius, `v = dir * max(|v|, 2.0)` with `dir = normalize(0.5*velocityDir + 0.5*axis)`. `KiteV.line()` passes the zones.
- Acceptance: SAFE' (with boosts) and FAST pass all gates; FAST line needs **<= 6 rockets** with boosts (was 8 without); no line touches a wall within 40 blocks after a boost; the expert time drops (record it; expect ~35-40 s).

#### N7. Checkpoints in the air, every ~150 blocks (engine E2/E3; FIXPLAN M1/S2 merged). 0.5 d
- Delete the ledges: `ledges()`, `ledge()`, `LEDGES`, `LEDGE_SPOTS`, `LEDGE_NAMES`, `ledgePy()`, the call in `generate()` (l.87) and `LEDGES.clear()` (l.81); `KiteV.ledges()` check (l.327) and its call.
- Delete the floor door in `screen()` (l.231-233).
- New checkpoint list, **11 checkpoints** in course order (s): `slalom 1` (116), first arch of turn 1 (230), turn 1 exit ring (353), `tunnel exit` (439), `masts 1` (569), first arch of turn 2 (720), turn 2 exit ring (846), `needle 1` (936), `swing 2` (1048), first arch of turn 3 (1210), turn 3 exit ring (1339). Max gap 151 blocks (569 -> 720). Keep it as data: `static final double[] CP_S = {...}` computed from the screen/arch/ring s values, not hard-coded numbers. In `feats()` replace the ledge loop (l.761-781): trigger = the whole canyon cross-section at that s, 3 deep (floor..crest, wall to wall; for turn points build it radially like the existing `alongZ` branch does for x/z); spawn = **one** `Spawn` on the safe line (lime centre for screens, ring centre for rings, `safeY(s)+0.3` on the centre line after an arch), **6 blocks past the plane** along the travel direction, `yaw` = course yaw at that s (`atan2(-(dx), dz)` of `KiteCourse.at(s+1) - at(s)`, as the current code computes), `pitch = 10`; `airSpeed = 1.2`.
- `MapFeatures.minRockets = 2` for Kite (E3).
- Acceptance: KiteV new check `checkpoints()`: 11 checkpoints, strictly increasing s, max gap between consecutive checkpoints (and start -> first, last -> finish) **<= 170 blocks**, every spawn point has >= 4 blocks clearance in all directions and the SAFE glide from it (v0 = 1.2, pitch 10) reaches the next gate in its opening (run `KiteGlide.fly` from the spawn).

#### N8. Finish: the whole canyon cross-section under a big arch (TSF I; supersedes FIXPLAN M2's 17x17 ring). 0.75 d
- `KiteCourse`: delete the `last wall` screen (l.281) and `LAST_H`. Keep the `K.FINISH` enum value (colour table) or delete it with its switch cases.
- `KiteFestival.field()` (l.560): delete the choke (l.564-570), `FinishRow.build` (l.572), hay (l.574-575); delete `DECOYS`, `PEN_X1/PEN_X2/PEN_Z1/PEN_Z2/CHOKE_Z`. Keep the picnic carpets and the goal kite landmark.
- New `finishArch(G g)` at leg D **z = 124**: two 5x5 pillars of `quartz_block`/`white_wool` against both walls from the floor to `crest + 6`, a 4-thick lintel across at `crest+2 .. crest+6`, a black/white **wool** checker band (no concrete: repo rule) hanging from the lintel down to `max(safeY,fastY)(s) + 10`, `sea_lantern` every 3 blocks along the lintel underside, the word `FINISH` with `g.text` on the lintel facing the approach (racers fly -Z).
- Finish volume: `d.pen = Region.of(floor(LD - HW), FIELD_Y + 1, 122, floor(LD + HW), crestY(s(124)) - 1, 126)` (whole cross-section, 5 deep). The contract still requires 8 `chickenSpawns` inside `pen` (`TgMapData.check`): add 8 `Spawn`s on the meadow inside it; with `race.finish: line` no chickens are spawned (`RaceGame` l.1428).
- `feats()`: `f.floorSafe` region (l.786) now starts at z **127** (after the line).
- Acceptance: KiteV finish check rewritten: the pen spans the whole canyon width and floor+1..crest-1 at z 122-126, every line's simulated path crosses it; the swept finish test (E5) is in place.

#### N9. Floor = crash, like TSF's floor = death (E4). 0.1 d
- `feats()`: `f.floorKills = true` (E4). `f.floorBlocks` add every strata/floor block used in N4/N5 (grass, moss, dirt, the flowers already there, plus the meadow) except the post-finish meadow (`floorSafe`).
- `d.notes.put("failure", ...)` (l.113): "touching the canyon floor = back to the last checkpoint (in the air)".
- Acceptance: KiteV `features()` lists floorKills true; SAFE line "lowest above the floor" >= 5 (it is 5.6 today).

#### N10. Validator + renders + docs. 1 d
- `KiteV`: add `sightlines()` (from each lime opening centre the segment to the next lime opening centre on the same leg has >= 1.0 clearance for every sample, except where the next gate is in a turn; report the count, require >= 80% of pairs), `lid()` (N4), `checkpoints()` (N7), boosts in `line()`/`fly()` (N6), arches clearance (N5), finish (N8). Delete the ledge, finish-row and chicken checks.
- `sh tools/b/kite_render.sh` (rewrites `previews/kite_festival_*.png` and `tools/b/out/`; that is expected now). Also run `python -E -P previews/kite_vs_tsf/src/kitepov.py <outdir>` after updating its camera list to 3 points 20-26 blocks before slalom 1, needle 3 and lift 2, and save them as `previews/kite_vs_tsf/after_*.png` next to the "before" images: the next gate must no longer fill the view, and the lime opening must be the brightest, most central thing.
- Update `README.md` (Kite section), `AUDIT.md` 5.4 pointer, the kit chat text (`RaceGame` ~l.468: "2 rockets" vs the real count) and remove "whack" HUD strings that still show on Race elytra maps (FIXPLAN S6).
- Acceptance: whole `kite_validation.txt` "ok" (no "FAIL"), all renders regenerated, docs updated.

#### N11. Crash FX like TSF (E6). 0.1 d
Kite needs nothing beyond E6. Acceptance: in a solo test (`/race` dev start on the local server only if the owner's normal test flow allows it; otherwise code review), a wall slam shows the burst and plays the sound.

**DO NOW total: about 9-10 agent-days** (engine 2, generator 6-6.5, validator/renders/docs 1.5). If the implementer must cut, cut in this order: N5 arches (keep chambers + pillars), then N11, never N2/N3/N7/N8.

### LATER (not now)

| # | Item | Why later |
|---|---|---|
| L1 | **Squeezes on the legs**: `hw(s)` down to 11-12 for 30-60 blocks between two gates (TSF's 17-25 squeezes), with gates in squeezes only 2-line. | Needs the N3 layout settled and a playtest of the chamber/arch rhythm first. |
| L2 | **Liquid curtains as obstacles** (TSF waterfalls/lava falls): 2-wide falling water columns from wall lips, `minecraft:water` added to `d.hazardBlocks` (gliding hitbox test `boxTouches` already exists). Owner decision: water as a hazard is new to Race. | New hazard type; check `boxTouches` with flowing water states. |
| L3 | **Par time, PB and splits** (TSF timer: ms action bar, par per tunnel, personal best): show "Par 0:45.0" at the start, split vs your best at every checkpoint, PB at the finish. Race already has the round timer; this is per-map data + HUD. | HUD work across games; MCC coin scoring rework is coming. |
| L4 | **Hidden side pockets** (TSF noxesium collectibles): 3-4 alcoves off the chambers with a coin bonus (`BonusGate` tier 1) and a tight exit back to the line. | Needs the chambers built first. |
| L5 | Ambient: canyon wind loop (vanilla `item.elytra.flying` is client-side; a soft `weather.rain` at low volume in squeezes), per-section music. | Sound pack scope. |
| L6 | Wrong-way / next-checkpoint HUD (FIXPLAN S5 / E4 there). | Course is sealed + lidded, wrong way is rare. |
| L7 | Arc gates inside turns, a second route variant, movers retune after the playtest (FIXPLAN LATER). | Unchanged. |
| L8 | Scenery pass: balloons/islands visible over the lowered crest; move 4 balloons to hang over the canyon above the lid (scenery only). | Cosmetic. |

---

## 3. Shared engine work (build once; reusable by Hylur, Frozen Canal, an imported TSF tunnel)

All in `game-plugins/Race` (`model/MapFeatures.java`, `RaceGame.java`, `CrashCheck.java`, `Settings.java`). Names are final; Hylur should reuse them.

### E1. `MapFeatures.ZoneKind.AIR_BOOST`: elytra boost ring (Clouds 2 feel)
Reuse the existing `Zone` + `Gate` (do not add a new BoostRing class).
- `enum ZoneKind { BOOST, SLOW, AIR_BOOST }`.
- Field meaning for `AIR_BOOST`: `gate` = the ring as an oriented slab (`cx, cz` centre, `dirX, dirZ` travel direction, `halfW` = radius, `halfD` = 1.5, `y0/y1` = centre y +- radius); `push` = target speed b/t; `cap` = max speed after the boost; `factor` = look weight (0 = ring axis only, 1 = pure look direction like Clouds 2); `cooldownTicks`; `onTicks/offTicks/phaseTicks` = 0; `parts` optional visuals; `sound` optional.
- Factory: `public static Zone airRing(String name, double cx, double cy, double cz, double dirX, double dirZ, double radius, double speed)` -> `new Zone(name, AIR_BOOST, new Gate(cx, cz, dirX, dirZ, radius, 1.5, cy - radius, cy + radius), speed, speed + 0.2, 0.5, 40, 0, 0, 0, List.of(), null)`.
- Runtime, `RaceGame.zoneStep()` (l.1124): today it `continue`s when there is no vehicle. Before that line: `if (z.kind() == AIR_BOOST) { airBoost(p, r, i, z, now, x0..z1); continue; }`. `airBoost`: require `p.getVehicle() == null && p.isGliding() && tick >= r.zoneCd[i] && z.gate().through(...) && z.gate().forward(...)` and the crossing point within `halfW` of the centre in 3D (`hypot(across, y - cy) <= halfW`, so the slab acts as a disc); then `r.zoneCd[i] = tick + cooldown`; `look = p.getLocation().getDirection()`; `axis = (dirX, 0, dirZ)`; `dir = normalize(factor * look + (1 - factor) * axis)`; `speed = min(cap, max(push, |r.vel|))`; `p.setVelocity(dir * speed)`; sound `ENTITY_FIREWORK_ROCKET_LAUNCH` 1.0/1.2 (or the pack's `mcc.ar.launch1` via `McmFx.packSound` like Ace Race), `McmFx.burst(now, Color.LIME, 20)`, `temp(r, "§a§l» BOOST »")`.
- Hylur: put one `airRing` on each main ring station with `dirX/dirZ` from the route tangent, radius = ring radius.

### E2. Air checkpoints: `MapFeatures.Checkpoint.airSpeed`
- Add an 8th record component `double airSpeed` to `Checkpoint`; the existing 7-, 5- and 6-argument constructors delegate with `airSpeed = 0`. Add a 6-arg convenience `Checkpoint(int order, String name, Region trigger, Spawn spawn, double airSpeed)` (one spawn, no boats, no gate, no branch).
- `RaceGame.respawn(...)` (l.855-858): after `placeAt(p, r, sp, bs, false)`, if `cp.airSpeed() > 0 && cur.map.kit() != Kit.BOAT`: `Vector d = dirFromYawPitch(sp.yaw(), sp.pitch()); p.setVelocity(d.multiply(cp.airSpeed())); glideNextTick(p);`.
- New helper `glideNextTick(Player p)` (copy of Ace Race `scheduleGlide`, `AceRace RaceGame` l.706): one tick later, if online, not on ground, wearing an elytra and not gliding, `setGliding(true)`.
- `placeAt` must teleport with the spawn's pitch (check `MapPlacer.loc(...)` passes `sp.pitch()`; add it if not).
- Existing respawn immunity (`IMMUNE_TICKS = 60`) and `CrashCheck`'s `fresh` reset cover the first ticks.

### E3. Rocket floor: `MapFeatures.minRockets`
- `public int minRockets = 0;` (0 = off). In `RaceGame` where a checkpoint is passed (`featureStep`, l.1008 block) and after every respawn: if the racer holds fewer firework rockets than `minRockets`, add the difference (`temp(r, "§6Rockets topped up")`).

### E4. Per-map floor kills: `MapFeatures.floorKills`
- `public Boolean floorKills = null;` (null = use `elytra.floor-kills`). `CrashCheck.step(...)` l.65: `boolean fk = mf.floorKills != null ? mf.floorKills : s.floorKills;` and use `fk`.

### E5. Swept finish test
- `RaceGame` l.1910 checks `finishVolume(data.pen).contains(x, y, z)` (point test; at 2+ b/t a racer can skip a thin volume). Keep the previous local position before `r.lastLoc = l` (l.1899) and use the existing static `through(finishVolume(data.pen), px, py, pz, x, y, z)` (l.932). Same for every map; no data change.

### E6. Crash/respawn feedback (TSF death effect)
- In `respawn(...)` when `hazard == true` or the reason came from `CrashCheck`: at the crash location, `McmFx.burst(loc, teamColor(r.side), 40)` + a 3x3x3 spread `world.spawnParticle(Particle.EXPLOSION, loc, 3, 1.5, 1.5, 1.5)` and `Sound.ENTITY_FIREWORK_ROCKET_BLAST` 1.0/0.8 for players within 50 blocks. Replace `ENTITY_CHICKEN_HURT` for elytra maps (boat maps keep it).

Order: E5, E4 (tiny), E2 + glideNextTick, E3, E1, E6. Each is independent; E1 and E2 are the ones Hylur needs.

---

## 4. KITE_FIXPLAN.md items: status under this plan

| FIXPLAN | Status here |
|---|---|
| M1 boost rings + air respawn + rocket floor | Kept: N1/E1-E3 + N6 + N7. Boost is now Clouds 2 style (set velocity, 2.0 b/t, look weight 0.5) instead of +0.35 additive. Boosts on 7 lime openings + 3 turn-exit rings, not on every lime. |
| M2 17x17 finish ring | **Replaced** by N8: finish = whole canyon cross-section under an arch (TSF). |
| M3 one centred lime 13-14 | **Changed** to lime 15x15 (TSF's tightest easy squeeze is 17x19), orange 9 above it, red 3x3 beside it; labels and lane flags removed (N3). Tutorial movers removed. |
| M4 plain walls, crest +11 | Kept and sharpened: natural strata palettes per leg, gates in the same rock, crest +12, **plus a hazard lid** (N4). |
| M5 delete ledges, door, decoys; floor kills | Kept (N7, N8, N9). |
| M6 start fix | Kept and extended: delay 0 **and** delete the two letterbox screens (N2). |
| S1 ring posts / NEXT beacons | Dropped: TSF shows direction through geometry and light, not signs. The froglight lime frame, sightlines (N10) and the arches do the job. |
| S2 8-9 checkpoints | Kept and raised: 11 air checkpoints, max gap 170 (N7). |
| S3 refill on checkpoints | Replaced by the rocket floor `minRockets = 2` at checkpoints (E3); gold refill openings stay. |
| S4 dead stretches | Replaced by chambers, split pillars, arches and turn-exit boost rings (N5, N6). |
| S5 wrong-way HUD | Later (L6). |
| S6 housekeeping | Kept (N10). |

---

## 5. Risks

- **Lime 15 + orange above** needs vertical room: where crest - floor is under ~40 (start of leg A, end of leg D), the orange goes to the side (rule in N3). Validator GAP check will flag any gate that does not fit; fix by moving the orange, never by shrinking the lime below 13.
- **Variable width (N5)** touches every `HW` use; the hazard boxes and `clearOfCanyon` must use `hw(s)` or balloons/islands may cut into the wider turns. The seal flood fill is the safety net.
- **Boost 2.0 b/t in a 37-wide canyon** with the wall-slam rule: the validator must show no wall contact within 40 blocks after any boost; if it fails, lower that ring to 1.7 or set look weight 0.3 there. Do not exceed 2.2 (Clouds 2).
- **The lid** turns "climbing over a gate" from a skip into a respawn; check the SAFE/FAST/HARD lines stay >= 4 below the lid everywhere (they are >= 12 below the crest).
- `plugins/` config: N2's `floor-drop-delay-seconds` change lands in `src/main/resources/config.yml`; the live server copy is not changed by this plan.
- Hylur/TSF agents may land E-pieces first: reuse theirs (see the grep at the top of section 2).
