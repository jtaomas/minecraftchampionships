> **Superseded by [KITE_VS_TSF_AUDIT.md](KITE_VS_TSF_AUDIT.md)** wherever the two differ (see its section 4).

# Kite Festival: fix plan (plan only, nothing changed in code, config, plugins/ or the server)

Inputs read: `ELYTRA_AUDIT.md` (K1-K9), `AUDIT.md` 5.4, `README.md`, `maps/b/KiteCourse.java`, `maps/b/KiteFestival.java`, `FeatureRuntime`/`RaceGame` checkpoint / refill / crash code, `config.yml` `elytra:` block, the audit renders, and Ace Race `RaceGame.checkRing/applyPad/respawn` (the Clouds 2 mechanics). Nothing was flown in game; flight numbers come from the repo validator (`tools/b/out/kite_validation.txt`). Sketches: `previews/kite_fixplan/` (`gate_before_after.png`, `finish_before_after.png`, `canyon_before_after.png`, `ring_flow_respawn.png`). They are schematic PIL drawings, not block renders (re-running `kite_render.sh` rewrites `previews/` and `tools/b/out/`, which this task forbids).

## Verdict
**FIX, do not replace.** The canyon, the 1,430-block course, the glide validator and the generator are sound; the owner's "not very good" is the presentation (unreadable walls, three equal frames, TGTTOS finish) plus missing engine behaviour (boost rings, air respawn). About **7-9 working days**: generator 3.5-4.5 d, shared engine 2-3 d, validator + one playtest 1.5 d. Must-haves alone (playable and fair) are about 4-5 days.

## What the code shows (confirmed against the audit)
- Gate = `KiteCourse.SCREENS` built by the static block (`row()`, `masts()`, `stack()`, `screen()`); rendered by `KiteFestival.screen()` (l.192) with `frameBlock()` (l.267) and `labels()` (l.282). Lime/orange/red positions come from `row(...)` dx args (+-10.5 / +-3 / +-13.5, alternating sides per gate) and `hole()` (y from `safeY/fastY`).
- Walls: `wallCol()` (l.145) = stone base + `CANVAS` stripes + `mural()` kites, crest from `KiteCourse.crestY()` = highest line within +-30, plus 16.
- Finish: last `screen("Finish & Field","last wall",D,124,3, Hole(x0(D,0,1), FIELD_Y+1, 1, LAST_H=12, K.FINISH))`; wall style 3 = black/white checker; `KiteFestival.field()` (l.560): hedge choke at `CHOKE_Z=96`, `FinishRow.build(... PEN_Z1=78 ...)`, hay, picnic carpets, landmark kite. Finish volume is the pen row (z 78), not the slit.
- Checkpoints: `feats()` (l.752) builds 5 checkpoints from `LEDGE_SPOTS`, spawns = ledge platform (standing). `ledges()`/`ledge()` (l.522-558) build the ladders.
- Start: `gantry()` (l.485), barrier glass at z 7, `elytra.floor-drop-delay-seconds: 3` in `config.yml` l.54, banner = the first `drop 1/2` screens (style 0 kite diamond).
- Respawn in `RaceGame.respawn(...)` (l.842-880) always `placeAt(...)` a standing spawn; refills in `RaceGame` l.1023 give `rf.rockets()` once per attempt.
- Ace Race reference: `checkRing` = plane-crossing test (prev vs cur position, `ring.radius`), adds `normal * strength` to velocity, per-player cooldown; `respawn` teleports to the last section's respawn with a loadout. We copy that idea.

## 1. Prioritised change list

Effort in agent-days (one agent, with validator rerun where noted). "Gen" = generator/data only, "Eng" = shared engine (see section 3).

### MUST (playable and fair)

| # | Change | Why | Where | Effort |
|---|---|---|---|---|
| M1 | **Shared engine E1+E2+E3: boost rings, air respawn at the last ring, forward-facing, rocket floor.** Make every lime opening a boost ring and every 2nd one a checkpoint ring; respawn in the air at the opening centre, facing the next gate, 0.9 b/t forward, rockets topped up to 3. | Owner direction: missing a ring must not mean a long walk/fall; rings replace rockets. Today a crash in the first 270 blocks = back to the gantry (K4). | Race engine (section 3); Kite data: `KiteFestival.feats()` l.752-790 replaces ledge checkpoints with ring checkpoints; add `f.boosts` per lime hole next to the `f.gates`/`f.refills` loop l.756-760. | Eng 2-3 d + Gen 0.5 d |
| M2 | **Finish = one big ring.** Replace the 1x12 slit by a 17x17 freestanding ring (plain wall around it, or no wall: ring on two pillars); finish volume = 5 deep box in the opening; delete choke, `FinishRow` pen, hay, decoy chickens. Raise the SAFE/FAST end of the profile so the ring centre is ~12 above the meadow (ring bottom must not touch the floor), land on the meadow after. | K3: 40 racers through 1 block, crash-kills on a graze, hay/chicken leftovers. Finish is "unmistakable" per owner. | `KiteCourse` last `screen(...)` line (l.~213) -> `new Hole(x0(D,0,17), FIELD_Y+12, 17,17, K.FINISH)`; `KiteCourse.SAFE/FAST` last 3 control points; `LAST_H` const unused after; `KiteFestival.field()` l.560-607 (delete choke l.563-570, `FinishRow.build` l.572, `hay`, keep carpets/landmark); set `d.pen`/finish region to the ring opening (`holeBox`) instead of `PEN_*`; `DECOYS`, `PEN_*`, `CHOKE_Z` removed; `frameBlock` FINISH case l.267 gets a 3-thick white/sea-lantern frame (m 1..3). Use a swept-plane finish test (README: 3.5 b/t tunnelling). Validator: rerun, check the 17x17 is hit by the safe line and the dive-out is survivable (`floorBlocks` and `floorSafe` l.793-795). | Gen 1 d (+0.5 for the finish test, part of E1) |
| M3 | **One default line per gate, big and centred.** Lime: 13-14 wide/tall, always dx 0 (small drift at most +-4 to keep a gentle slalom), same height rule (on `safeY`). Orange/red become small frames offset vertically or at the far sides, never between you and the lime ring. Remove the "E/M/H" label plates (the colour is the sign) and the hanging lane flags. | K5: 3 equal frames, lime jumps side to side, wrong choice at speed = crash. Clouds 2: one obvious thing to aim at. | `KiteCourse`: `row()` (l.~176) uses dx `e` argument; change all `row(...)`/`masts()`/`stack()` calls (l.~186-240) so `e` is 0 (or +-4), `WE` 9 -> 13; check `GAP`=5 clearance; `KiteFestival.labels()` l.282 call at end of `screen()` l.237 removed; `gateDeco()` l.310 lane flags removed (keep crossbeam). Validator rerun (`KiteV` gate checks and mover coverage, since lime gets wider). | Gen 1.5-2 d |
| M4 | **Plain, quiet canyon walls + lower crest.** One muted tone per leg (e.g. sand/stone), no stripes, no `mural()` diamonds near gates; colour only on lime/orange/red frames and ring pillars. Lower `crestY` to highest line + 10-12 on legs B-D (keep 16 on A so the gantry view stays), so sky, balloons, islands and the goal kite are visible from the line. | K1: biggest gap to Clouds 2 (`kite_pov_mast_forest.png`). | `KiteFestival.wallCol()` l.145-165: drop `CANVAS` stripes (`cv[...]` branch) and `BUNTING`; `mural()` l.167 return null except far from gates (or delete); `KiteCourse.ensure()` crest formula l.~246 (`mx + 16` -> `mx + 11`, per-leg override); keep `walls must stay closed` (sealed canyon check, rerun flood fill in `KiteV`: more open sky above the lowered crest is fine because gates are floor-to-crest, but hazard boxes above/outside crest need re-check `hazards()` l.685). Also drop mast-row stripes (`style 1` in `screen()` l.209-212). | Gen 1-1.5 d |
| M5 | **Delete TGTTOS leftovers.** Remove ledges + ladders (`ledges()`, `LEDGE_SPOTS`, `LEDGE_NAMES`, `LEDGES`), the walk-through `door` at the floor (screen() l.231-233), decoys. A racer on the meadow is already handled by air respawn (floor touch counts as crash, set `floor-kills: true` for this map). | K2/K9: two ways to skip the route; dead weight. | `KiteFestival` l.62-63, 522-558, 715-719, 55-60; `generate()` l.101 `ledges(g)`; `feats()` ledge block. `config.yml` `elytra.floor-kills` (map opt-in better than global: `MapFeatures.floorKills`). | Gen 0.5 d |
| M6 | **Start fix.** `elytra.floor-drop-delay-seconds` -> 0 (Race has `punching: false`); first gate opening visible from the gantry: lower the first two `rect(... 37, 7)` letterbox screens or replace with a single big lime ring at s~30 straight ahead; remove the "huge dark blue banner" (style 0 blue diamond on drop 1/2). | K6; the first 5 s decide first impressions. | `config.yml` l.54; `KiteCourse` `drop 1/drop 2` lines; `KiteFestival.screen()` style 0 colours l.215-222. | Gen/cfg 0.5 d |

### SHOULD

| # | Change | Why | Where | Effort |
|---|---|---|---|---|
| S1 | **Ring posts + NEXT beacons**: a tall lime pillar pair with a light-beam (sea lantern column) on each side of the lime ring, visible 100+ blocks ahead; a floating arrow/banner of the line colour above each gate; hairpin guide: a row of lime lanterns on the inside of each turn. | "Direction must always be obvious"; Clouds 2 landmark language. | New `ringPosts(G, Screen, Hole)` in `KiteFestival`, called next to `gateDeco()` in `generate()` l.105; `gateDeco()` itself trimmed. | Gen 1 d |
| S2 | **Checkpoint density 8-9** (one per ~170 blocks, every 2nd lime ring) + checkpoint ring in the middle of each hairpin. | Today the first checkpoint is at s~270 (K4). | `feats()` checkpoint loop uses a `CP_SCREENS` list (like `REFILL_SCREENS` l.722) instead of `LEDGE_SPOTS`. | Gen 0.5 d (with M1) |
| S3 | **Refill rings on every checkpoint ring** and a rocket floor; drop hoarding (K8). Keep +2 on gold refills. | 6 rockets all race is a hoarding game; fast line needs 8. | `REFILL_SCREENS`, `REFILL` l.722-723; floor in engine E3. | Gen 0.25 d |
| S4 | **Dead stretches**: add a ring (boost) every ~60 blocks on the three 220-250 block hairpin stretches (`turn 1/2/3`): a lime ring on the apex and a "gust" boost. | K7: 7-9 s of nothing. | New screens on the turn pieces (`KiteCourse.PIECES` arcs); screens are currently leg-only (`sOn(leg,z)`), so arc gates need a small new `Screen` variant (centre + yaw), or place rings on the entry/exit straight of each turn instead (cheaper, no model change). | Gen 1 d (straights only) / 2 d (arc gates) |
| S5 | **Wrong-way / direction HUD**: "TURN AROUND" if the flight vector is against `KiteCourse.at(s+1)-at(s)` for 1 s; show distance to the next ring in the action bar. | Direction always obvious. | Engine E4. | Eng 0.5 d |
| S6 | **Housekeeping**: chat kit text ("2 rockets" vs real 6), remove "whack" HUD strings (README "Not verified"), update `README.md`/`AUDIT.md`. | K9 | `RaceGame` kit-count text (l.~468), `Settings`. | 0.25 d |

### LATER
- Hard-line rings as boost+bonus only (cosmetic/score; coins already come from `bonus`).
- Moving obstacles tune-up (21 movers; owner: not needed now; keep, but consider `movers().clear()` behind a config flag until the new layout is validated; the movers are validated only for the old hole positions, so any hole move requires `KiteV` rerun anyway).
- Scenery pass: islands and balloons are there (`skyDecor`), after M4 check they look right from the new line of sight.
- Arc gates, a second route variant, 40-racer rubber-banding tuning after the playtest.

## 2. Biggest visual changes (before/after)
- `previews/kite_fixplan/gate_before_after.png`: three side-by-side frames on 54-tall stripes vs one 14x14 lime ring in a plain wall, small optional frames above it, pillars + NEXT banner.
- `previews/kite_fixplan/canyon_before_after.png`: what the pilot sees at the flight line (stripes only vs sky, balloons, islands).
- `previews/kite_fixplan/finish_before_after.png`: slit + choke + pen vs a freestanding 17x17 ring and open run-out.
- `previews/kite_fixplan/ring_flow_respawn.png`: ring chain with boost and air respawn (the miss path).

## 3. Shared engine work (build once; Hylur, Frozen Canal and any future elytra map reuse it)
Flagged in `Race` (`RaceGame`, `FeatureRuntime`, `MapFeatures`, `Settings`). Kite is the first user, so build it with Kite.

- **E1 Boost rings.** New `MapFeatures.BoostRing(name, center, normal, radius, strength, cooldownTicks)` list `f.boosts`. In `RaceGame` per-racer step (next to the refill loop l.1023), do Ace Race's `checkRing`: plane crossing from prev to cur position, `hit.distance(center) <= radius`, `isGliding`, per-racer cooldown; `v += normal * strength`, then cap horizontal speed (Ace Race caps 0.9 b/t) and play a chime plus a particle ring. For Kite: lime strength ~0.35, cap ~1.3 b/t; no boost in the 40 blocks before a hairpin (scrub already costs 25-40%). Use the same swept-plane test for the finish ring (fixes the README tunnelling note). Effort 1 d. Also feeds `KiteGlide`/`KiteV` (the validator must model the impulse, 0.5 d).
- **E2 Air respawn.** `MapFeatures.Checkpoint` gets `airSpeed` (>0 = air checkpoint) and the spawn yaw/pitch toward the next gate. In `RaceGame.respawn(...)` -> `placeAt(...)` branch (l.857-860): if the checkpoint is `air`, teleport to the ring centre, set velocity `dir * airSpeed`, `setGliding(true)` one tick later (Ace Race `scheduleGlide`), give 3 rockets (E3), 20-tick immunity (existing respawn immunity `r.respawnGrace` equivalent l.96). The checkpoint trigger is already the opening region, so the same box serves as the spawn. Kit refill on respawn already exists ("Kit refilled"). Effort 1 d.
- **E3 Rocket floor.** `elytra.min-rockets: 3` topped up at every checkpoint ring and on respawn; empty-inventory timer (2 s with 0 rockets: +1). Effort 0.25 d. Replaces K8 hoarding.
- **E4 Wrong-way + next-ring HUD.** Per-map "course direction" provider (centre line for Kite; ring-to-ring vector for imported maps) -> HUD "TURN AROUND" and "ring in 120 m" action bar. Effort 0.5 d; the imported Hylur maps need a `course:` block as well (their audit), not part of Kite.
- **E5 Per-map crash/floor opt-in.** `MapFeatures.floorKills` (floor touch = crash into air respawn) instead of the global `elytra.floor-kills`; Kite sets true after E2 exists. Effort 0.25 d.
Order: E2 + E3 first (they remove the pain even before the new layout), then E1, then E4.

## 4. Order of work
1. Config/cheap: M6 (delay 0), M5 (delete ledges, decoys, door). 
2. Engine E2 + E3 + checkpoint list (M1, S2) and a quick 10-bot or solo test of the air respawn.
3. M4 (walls/crest) + M3 (one lime ring) + M2 (finish ring) together, then `sh tools/b/kite_render.sh`: validator must still pass (27/27 gates, safe line, sealed canyon 0 outside cells, movers still 20-35% closed/open rule, finish ring hit).
4. E1 boosts + KiteGlide impulse + S1 posts.
5. S4/S3/S5/S6, then a playtest with 8+ players (crash threshold, 40-racer start, boost cap, finish ring at speed).

## 5. Risks and notes
- Widening lime from 9 to 13-14 and centring it changes `KiteV` mover-coverage thresholds and `GAP`=5 clearances (orange/red must still fit); budget a validator iteration.
- Lowering the crest: the canyon is sealed by hazard boxes outside the walls (`hazards()` l.685). Confirm they sit above the new crest or a racer can leave over the wall; the validator's flood fill checks this.
- Raising the end of the SAFE/FAST profile by ~12 shortens the descent over 90 blocks; check `KiteGlide` still arrives with enough speed (the last control points of `SAFE`/`FAST`, l.~70-75).
- Boosts change the validator expert time (43 s) and the rocket budget; re-baseline after E1 (expect faster; consider lowering `EXTRA_ROCKETS`, since rocket floor 3 replaces the +4 kit).
- If the owner will not fund engine work (E1-E5, 2-3 days), Kite still improves with M2-M6 (4-5 d), but the "missed ring = long fall" problem remains; the audit's alternative is folding Kite into Ace Race, which already has rings and air-style respawn.
- Not verified in game; line numbers refer to the files as read today and will drift.
